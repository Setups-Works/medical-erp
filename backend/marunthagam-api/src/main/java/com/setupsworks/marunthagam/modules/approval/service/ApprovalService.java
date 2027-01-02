package com.setupsworks.marunthagam.modules.approval.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalHandler;
import com.setupsworks.marunthagam.modules.approval.repository.ApprovalStore;
import com.setupsworks.marunthagam.modules.approval.repository.ApprovalStore.Request;
import com.setupsworks.marunthagam.modules.approval.repository.ApprovalStore.Rule;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Approval workflows (PLT-19). Per approval type a business switches the rule on and sets the value above which a document
 * needs a second person's approval; a module asks {@link ApprovalGate#check} before acting (a purchase order is issued only
 * once approved). Approvers (approval.request.decide) are told when a request is made; the requester is told the answer. A person
 * can't approve their own request unless the rule allows it. A request is decided once; a rejected document can be
 * asked about again (a new request). Rules (builder's, confidence C): strictly above the threshold needs approval, the
 * rule is off until the owner switches it on.
 */
@Service
public class ApprovalService implements ApprovalGate {

    public static final String VIEW = "approval.request.view";
    public static final String DECIDE = "approval.request.decide";
    public static final String RULES = "approval.rule.manage";
    public static final String DISCOUNT_REQUEST = "approval.discount.request";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    static final List<String> STATUSES = List.of("PENDING", "APPROVED", "REJECTED", "CANCELLED");

    @Schema(name = "ApprovalDiscountRequest")
    public record DiscountRequest(UUID billKey, UUID branchId, String percent, String note) {
    }

    @Schema(name = "ApprovalTypeView")
    public record TypeView(String code, String label, boolean amountBased) {
    }

    @Schema(name = "ApprovalRuleView")
    public record RuleView(String type, String label, boolean amountBased, boolean enabled, String threshold, boolean allowSelfApproval, long version) {
    }

    @Schema(name = "ApprovalRuleRequest")
    public record RuleRequest(Boolean enabled, String threshold, Boolean allowSelfApproval) {
    }

    @Schema(name = "ApprovalOptions")
    public record Options(List<TypeView> types, List<RuleView> rules, boolean canDecide, boolean canManageRules) {
    }

    @Schema(name = "ApprovalSummary")
    public record Summary(UUID id, String type, String typeLabel, String entityNo, String summary, String amount, String status, String requestedBy,
            Instant requestedAt, String decidedBy, Instant decidedAt) {
    }

    @Schema(name = "ApprovalPage")
    public record Page(List<Summary> items, Map<String, Long> counts, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "ApprovalDetail")
    public record Detail(UUID id, String type, String typeLabel, UUID entityId, UUID subjectId, String entityNo, UUID branchId, String amount, String summary, String status,
            UUID requestedById, String requestedBy, Instant requestedAt, String decidedBy, Instant decidedAt, String decisionNote, boolean canDecide, long version) {
    }

    private final ApprovalStore store;
    private final AuditPeople people;
    private final AlertRecipients recipients;
    private final InAppNotifier notifier;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final TransactionTemplate ownTransaction;
    // Looked up when a decision is made, not at start-up: the handlers belong to modules that themselves call this gate.
    private final org.springframework.beans.factory.ObjectProvider<ApprovalHandler> handlers;

    ApprovalService(org.springframework.beans.factory.ObjectProvider<ApprovalHandler> handlers, ApprovalStore store, AuditPeople people, AlertRecipients recipients, InAppNotifier notifier, AuditRecorder audit,
            PermissionChecker permissions, Clock clock, PlatformTransactionManager transactions) {
        this.handlers = handlers;
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.store = store;
        this.people = people;
        this.recipients = recipients;
        this.notifier = notifier;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ the gate other modules call

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> approvalAbove(String type) {
        return store.rule(TenantContext.requireTenantId(), type).filter(Rule::enabled).map(Rule::threshold);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result check(String type, UUID entityId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID requestedBy) {
        UUID tenantId = TenantContext.requireTenantId();
        Rule rule = store.rule(tenantId, type).orElse(null);
        if (rule == null || !rule.enabled() || amount.compareTo(rule.threshold()) <= 0) {
            return new Result(Outcome.NOT_REQUIRED, null);
        }
        Request live = store.live(tenantId, type, entityId).orElse(null);
        if (live != null) {
            return new Result("APPROVED".equals(live.status()) ? Outcome.APPROVED : Outcome.PENDING, live.id());
        }
        Instant now = clock.instant();
        UUID id;
        try {
            id = store.insert(tenantId, type, entityId, entityNo, branchId, amount, summary.length() > 200 ? summary.substring(0, 200) : summary, requestedBy, now);
        } catch (DuplicateKeyException e) {
            Request raced = store.live(tenantId, type, entityId).orElseThrow(() -> e);
            return new Result("APPROVED".equals(raced.status()) ? Outcome.APPROVED : Outcome.PENDING, raced.id());
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.APPROVAL, id, "Approval asked: " + summary));
        notifyApprovers(tenantId, requestedBy, type, summary);
        return new Result(Outcome.PENDING, id);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result request(String type, UUID entityId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID requestedBy) {
        UUID tenantId = TenantContext.requireTenantId();
        Request live = store.live(tenantId, type, entityId).orElse(null);
        if (live != null) {
            return new Result("APPROVED".equals(live.status()) ? Outcome.APPROVED : Outcome.PENDING, live.id());
        }
        UUID id = store.insert(tenantId, type, entityId, entityNo, branchId, amount, cut(summary, 200), requestedBy, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.APPROVAL, id, "Approval asked: " + summary));
        notifyApprovers(tenantId, requestedBy, type, summary);
        return new Result(Outcome.PENDING, id);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void withdraw(String type, UUID entityId, UUID by) {
        UUID tenantId = TenantContext.requireTenantId();
        store.live(tenantId, type, entityId).ifPresent(live -> {
            if (store.withdraw(tenantId, live.id(), by, clock.instant())) {
                audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.APPROVAL, live.id(),
                        "Approval withdrawn because the document changed: " + live.summary()));
            }
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireSecondPerson(String type, String change, String summary) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!store.rule(tenantId, type).map(Rule::enabled).orElse(false)) {
            return;
        }
        UUID userId = TenantContext.userId().orElseThrow();
        UUID key = UUID.nameUUIDFromBytes((type + "|" + change).getBytes(StandardCharsets.UTF_8));
        Request live = store.live(tenantId, type, key).orElse(null);
        if (live != null && "APPROVED".equals(live.status()) && store.markUsed(tenantId, live.id(), userId, clock.instant())) {
            return;
        }
        if (live == null) {
            try {
                // Its own transaction: the request stays although the refused change rolls back.
                ownTransaction.executeWithoutResult(tx -> {
                    UUID id = store.insert(tenantId, type, key, null, null, BigDecimal.ZERO, cut(summary, 200), userId, clock.instant());
                    audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.APPROVAL, id, "Approval asked: " + summary));
                    notifyApprovers(tenantId, userId, type, summary);
                });
            } catch (DuplicateKeyException e) {
                // the same change was sent at the same moment: that request waits
            }
        }
        throw new MarunthagamException(HttpStatus.CONFLICT, "APPROVAL_SETTING_REQUIRED",
                "This change needs a second person. It was sent for approval: save the same change again once it is approved.");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result requestFor(String type, UUID entityId, UUID subjectId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID requestedBy) {
        UUID tenantId = TenantContext.requireTenantId();
        Request live = store.live(tenantId, type, entityId).orElse(null);
        if (live != null) {
            return new Result("APPROVED".equals(live.status()) ? Outcome.APPROVED : Outcome.PENDING, live.id());
        }
        UUID id = store.insertFor(tenantId, type, entityId, subjectId, entityNo, branchId, amount, cut(summary, 200), requestedBy, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.APPROVAL, id, "Approval asked: " + summary));
        notifyApprovers(tenantId, requestedBy, type, summary);
        return new Result(Outcome.PENDING, id);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean pendingFor(String type, UUID subjectId) {
        return store.pendingFor(TenantContext.requireTenantId(), type, subjectId);
    }

    @Override
    @Transactional
    public void resolve(String type, UUID entityId, String status, UUID by, String note) {
        UUID tenantId = TenantContext.requireTenantId();
        Request r = store.pending(tenantId, type, entityId).orElse(null);
        if (r == null) {
            return;
        }
        Request locked = store.find(tenantId, r.id(), true).orElse(null);
        if (locked == null || !"PENDING".equals(locked.status())) {
            return;
        }
        String text = note == null || note.isBlank() ? null : cut(note.trim(), 200);
        if (store.decide(tenantId, locked.id(), locked.version(), status, "REJECTED".equals(status) && text == null ? "Rejected" : text, by, clock.instant())) {
            audit.record(AuditEvent.of("APPROVED".equals(status) ? AuditAction.APPROVE : "REJECTED".equals(status) ? AuditAction.REJECT : AuditAction.CANCEL, AuditEntity.APPROVAL, locked.id(),
                    status.charAt(0) + status.substring(1).toLowerCase(Locale.ROOT) + " on the document's own page: " + locked.summary()));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean approved(String type, UUID entityId, BigDecimal atLeast) {
        return store.live(TenantContext.requireTenantId(), type, entityId)
                .filter(r -> "APPROVED".equals(r.status()) && r.amount().compareTo(atLeast) >= 0).isPresent();
    }

    private void notifyApprovers(UUID tenantId, UUID requestedBy, String type, String summary) {
        for (UUID approver : recipients.holdersOf(tenantId, DECIDE)) {
            if (!approver.equals(requestedBy)) {
                notifier.notify(approver, new InAppNotifier.Notice("APPROVAL_REQUEST", InAppNotifier.Severity.WARNING, cut("Approval needed: " + summary, 120),
                        null, "/admin/approvals/?type=" + type.toLowerCase(Locale.ROOT)));
            }
        }
    }

    /** A counter person asks for a discount above their limit on the bill with this client id (POS-21). One request per bill. */
    @Transactional
    public Detail requestDiscount(DiscountRequest cmd) {
        permissions.require(DISCOUNT_REQUEST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        if (cmd.billKey() == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_DISCOUNT_INVALID", "The bill is missing.").setProperty("field", "billKey");
        }
        BigDecimal pct;
        try {
            pct = new BigDecimal(cmd.percent() == null ? "" : cmd.percent().trim());
        } catch (NumberFormatException e) {
            pct = BigDecimal.valueOf(-1);
        }
        if (pct.signum() <= 0 || pct.compareTo(BigDecimal.valueOf(100)) > 0 || pct.scale() > 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_DISCOUNT_INVALID", "Enter a discount above 0 and up to 100, with up to 2 decimals.").setProperty("field", "percent");
        }
        String note = cmd.note() == null || cmd.note().isBlank() ? null : cmd.note().trim();
        if (note != null && (note.length() > 100 || note.matches(".*\\p{Cntrl}.*"))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_DISCOUNT_INVALID", "Keep the note under 100 characters.").setProperty("field", "note");
        }
        UUID billKey = cmd.billKey();
        BigDecimal asked = pct;
        Request live = store.live(tenantId, "DISCOUNT", billKey).orElse(null);
        if (live != null) {
            if (live.amount().compareTo(asked) >= 0) {
                return detail(tenantId, live);
            }
            throw new MarunthagamException(HttpStatus.CONFLICT, "APPROVAL_DISCOUNT_EXISTS",
                    "A request for this bill is already " + live.status().toLowerCase(Locale.ROOT) + " for a lower discount. Withdraw it first to ask for more.");
        }
        String summary = "Discount of " + asked.stripTrailingZeros().toPlainString() + "% on a counter bill" + (note == null ? "" : ": " + note);
        UUID id = store.insert(tenantId, "DISCOUNT", billKey, null, cmd.branchId(), asked, cut(summary, 200), userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.APPROVAL, id, "Approval asked: " + summary));
        notifyApprovers(tenantId, userId, "DISCOUNT", summary);
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<ApprovalStore.Type> types = store.types();
        Map<String, Rule> rules = new LinkedHashMap<>();
        store.rules(tenantId).forEach(r -> rules.put(r.type(), r));
        List<RuleView> views = types.stream().filter(ApprovalStore.Type::ruleBased).map(t -> {
            Rule r = rules.get(t.code());
            return new RuleView(t.code(), t.label(), t.amountBased(), r != null && r.enabled(), r == null ? "0" : plain(r.threshold()), r != null && r.allowSelfApproval(), r == null ? 0 : r.version());
        }).toList();
        return new Options(types.stream().map(t -> new TypeView(t.code(), t.label(), t.amountBased())).toList(), views, permissions.has(DECIDE), permissions.has(RULES));
    }

    @Transactional(readOnly = true)
    public Page list(String type, String status, LocalDate decidedOn, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String t = type == null || type.isBlank() ? null : knownType(type);
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_STATUS_INVALID", "Status must be one of " + String.join(", ", STATUSES) + ".");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        UUID onlyBy = permissions.has(DECIDE) ? null : TenantContext.userId().orElse(null);
        ApprovalStore.Decided decided = decidedOn == null ? null
                : new ApprovalStore.Decided(decidedOn.atStartOfDay(ZONE).toInstant(), decidedOn.plusDays(1).atStartOfDay(ZONE).toInstant());
        long total = store.count(tenantId, t, st, decided, like, onlyBy);
        long offset = (long) page * size;
        Map<UUID, String> names = people.names(tenantId);
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, t, st, decided, like, onlyBy, (int) offset, size).stream()
                .map(r -> new Summary(r.id(), r.type(), r.typeLabel(), r.entityNo(), r.summary(), plain(r.amount()), r.status(), names.get(r.requestedBy()), r.requestedAt(),
                        r.decidedBy() == null ? null : names.get(r.decidedBy()), r.decidedAt())).toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        store.counts(tenantId, t, onlyBy).forEach(c -> counts.put(c[0], Long.parseLong(c[1])));
        return new Page(rows, counts, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Request r = find(tenantId, id, false);
        // Counter staff who can't decide see only what they asked themselves.
        if (!permissions.has(DECIDE) && !r.requestedBy().equals(TenantContext.userId().orElse(null))) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "APPROVAL_NOT_FOUND", "This request doesn't exist.");
        }
        return detail(tenantId, r);
    }

    // ------------------------------------------------------------------ the rules

    @Transactional
    public RuleView setRule(String type, RuleRequest cmd, String ifMatch) {
        permissions.require(RULES);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        ApprovalStore.Type t = store.types().stream().filter(x -> x.code().equals(type) && x.ruleBased()).findFirst().orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "APPROVAL_TYPE_NOT_FOUND", "There is no such approval."));
        BigDecimal threshold = t.amountBased() ? threshold(cmd.threshold()) : BigDecimal.ZERO;
        Instant now = clock.instant();
        Rule before = store.rule(tenantId, type).orElse(null);
        if (before == null) {
            if (Versions.fromIfMatch(ifMatch) != 0) {
                throw conflict();
            }
            store.insertRule(tenantId, type, Boolean.TRUE.equals(cmd.enabled()), threshold, Boolean.TRUE.equals(cmd.allowSelfApproval()), userId, now);
        } else if (ifMatch == null || Versions.fromIfMatch(ifMatch) != before.version()
                || !store.updateRule(tenantId, type, before.version(), Boolean.TRUE.equals(cmd.enabled()), threshold, Boolean.TRUE.equals(cmd.allowSelfApproval()), userId, now)) {
            throw conflict();
        }
        Rule after = store.rule(tenantId, type).orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.APPROVAL, after.id(), "Approval rule " + t.label() + ": "
                + (!after.enabled() ? "off" : t.amountBased() ? "on above " + plain(threshold) : "on")).before(before == null ? null : ruleSnapshot(before)).after(ruleSnapshot(after)));
        return new RuleView(type, t.label(), t.amountBased(), after.enabled(), plain(after.threshold()), after.allowSelfApproval(), after.version());
    }

    // ------------------------------------------------------------------ decisions

    @Transactional
    public Detail approve(UUID id, String note, String ifMatch) {
        return decide(id, "APPROVED", note, ifMatch);
    }

    @Transactional
    public Detail reject(UUID id, String note, String ifMatch) {
        if (note == null || note.trim().length() < 3) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_NOTE_REQUIRED", "Give a reason of 3 to 200 characters.").setProperty("field", "note");
        }
        return decide(id, "REJECTED", note, ifMatch);
    }

    /** The person who asked withdraws a request nobody has decided; an approver may too. */
    @Transactional
    public Detail cancel(UUID id, String note, String ifMatch) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Request r = find(tenantId, id, true);
        if (!permissions.has(DECIDE) && !r.requestedBy().equals(userId)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
        }
        return finish(tenantId, userId, r, "CANCELLED", note, ifMatch);
    }

    private Detail decide(UUID id, String status, String note, String ifMatch) {
        permissions.require(DECIDE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Request r = find(tenantId, id, true);
        if (r.requestedBy().equals(userId) && !store.rule(tenantId, r.type()).map(Rule::allowSelfApproval).orElse(false)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "APPROVAL_SELF_DECISION", "Someone else has to decide a request you made.");
        }
        return finish(tenantId, userId, r, status, note, ifMatch);
    }

    private Detail finish(UUID tenantId, UUID userId, Request r, String status, String note, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != r.version()) {
            throw conflict();
        }
        if (!"PENDING".equals(r.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "APPROVAL_NOT_PENDING", "This request is already " + r.status().toLowerCase(Locale.ROOT) + ".");
        }
        String text = note == null || note.isBlank() ? null : note.trim();
        if (text != null && (text.length() > 200 || text.length() < 3 && "REJECTED".equals(status) || text.matches(".*\\p{Cntrl}.*"))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_NOTE_INVALID", "A note is 3 to 200 characters.").setProperty("field", "note");
        }
        if (!store.decide(tenantId, r.id(), r.version(), status, text, userId, clock.instant())) {
            throw conflict();
        }
        // The module that asked does its part in this transaction, as the deciding person; its refusal undoes the decision.
        ApprovalHandler.Request asked = new ApprovalHandler.Request(r.id(), r.entityId(), store.subjectOf(tenantId, r.id()).orElse(null), r.amount(), r.summary(), r.requestedBy(), text);
        handlers.orderedStream().filter(h -> h.type().equals(r.type())).forEach(h -> {
            switch (status) {
                case "APPROVED" -> h.approved(asked);
                case "REJECTED" -> h.rejected(asked);
                default -> h.cancelled(asked);
            }
        });
        AuditAction action = switch (status) {
            case "APPROVED" -> AuditAction.APPROVE;
            case "REJECTED" -> AuditAction.REJECT;
            default -> AuditAction.CANCEL;
        };
        audit.record(AuditEvent.of(action, AuditEntity.APPROVAL, r.id(), status.charAt(0) + status.substring(1).toLowerCase(Locale.ROOT) + ": " + r.summary()));
        if (!"CANCELLED".equals(status) && !r.requestedBy().equals(userId)) {
            notifier.notify(r.requestedBy(), new InAppNotifier.Notice("APPROVAL_DECISION", "APPROVED".equals(status) ? InAppNotifier.Severity.INFO : InAppNotifier.Severity.WARNING,
                    cut(("APPROVED".equals(status) ? "Approved: " : "Rejected: ") + r.summary(), 120), text == null ? null : cut(text, 500), "/admin/approvals/?type=" + r.type().toLowerCase(Locale.ROOT)));
        }
        return detail(tenantId, find(tenantId, r.id(), false));
    }

    // ------------------------------------------------------------------ helpers

    private String knownType(String type) {
        String t = type.trim().toUpperCase(Locale.ROOT);
        if (store.types().stream().noneMatch(x -> x.code().equals(t))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_TYPE_INVALID", "Choose an approval type from the list.");
        }
        return t;
    }

    private Request find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "APPROVAL_NOT_FOUND", "This request doesn't exist."));
    }

    private Detail detail(UUID tenantId, Request r) {
        Map<UUID, String> names = people.names(tenantId);
        UUID me = TenantContext.userId().orElse(null);
        boolean selfOk = store.rule(tenantId, r.type()).map(Rule::allowSelfApproval).orElse(false);
        return new Detail(r.id(), r.type(), r.typeLabel(), r.entityId(), store.subjectOf(tenantId, r.id()).orElse(null), r.entityNo(), r.branchId(), plain(r.amount()), r.summary(), r.status(), r.requestedBy(),
                names.get(r.requestedBy()), r.requestedAt(), r.decidedBy() == null ? null : names.get(r.decidedBy()), r.decidedAt(), r.decisionNote(),
                "PENDING".equals(r.status()) && permissions.has(DECIDE) && (selfOk || !r.requestedBy().equals(me)), r.version());
    }

    private static BigDecimal threshold(String text) {
        try {
            BigDecimal v = new BigDecimal(text == null ? "" : text.trim());
            if (v.signum() >= 0 && v.compareTo(new BigDecimal("10000000000")) < 0 && v.scale() <= 2) {
                return v;
            }
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "APPROVAL_THRESHOLD_INVALID", "Enter an amount of 0 or more, with up to 2 decimals.").setProperty("field", "threshold");
    }

    private static Map<String, Object> ruleSnapshot(Rule r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", r.enabled());
        m.put("threshold", plain(r.threshold()));
        m.put("allowSelfApproval", r.allowSelfApproval());
        return m;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n - 1) + "…";
    }

    private static String plain(BigDecimal v) {
        return v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
