package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.PostingRuleStore;
import com.setupsworks.marunthagam.modules.accounting.repository.PostingRuleStore.RuleRow;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posting rules (ACX-17): which system ledger each part of a document's voucher lands in, by code, effective-dated. The posters ask {@link #code} for the
 * rule in force on the document's date; no rule means the posting is refused (422 ACCOUNTING_POSTING_RULE_MISSING) rather than guessed. A business adds a rule
 * from today or a later date (never in the past, so no history is rewritten); vouchers already posted never change; a coming rule can be removed before it starts.
 * Reading needs accounting.posting.view, changing accounting.posting.manage. Rules of mine (confidence C): a ledger must be one of the chart's system ledgers of
 * a kind the role allows; at most one rule per role and start date; at most a year ahead.
 */
@Service
public class PostingRuleService {

    public static final String VIEW = "accounting.posting.view";
    public static final String MANAGE = "accounting.posting.manage";
    static final int MAX_DAYS_AHEAD = 366;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    @Schema(name = "PostingRuleLedger")
    public record LedgerChoice(String code, String name, String kind) {
    }

    @Schema(name = "PostingRuleStep")
    public record Step(UUID id, String ledgerCode, String ledgerName, LocalDate effectiveFrom, boolean own) {
    }

    @Schema(name = "PostingRuleRole")
    public record RoleView(String role, String label, List<String> allowedKinds, Step current, List<Step> upcoming, List<Step> history) {
    }

    @Schema(name = "PostingRuleEvent")
    public record EventView(String event, String label, String note, List<RoleView> roles) {
    }

    @Schema(name = "PostingRules")
    public record Rules(LocalDate today, List<EventView> events, List<LedgerChoice> ledgers) {
    }

    private final PostingRuleStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    PostingRuleService(PostingRuleStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the posters call: the system ledger code for the part of the document on its date, or the refusal. No permission check: it runs inside a document's own transaction. */
    @Transactional(readOnly = true)
    public String code(UUID tenantId, String event, String role, LocalDate on) {
        return store.codeOn(tenantId, event, role, on).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_POSTING_RULE_MISSING",
                "The books have no rule for where to post " + role.toLowerCase(Locale.ROOT).replace('_', ' ') + " of this " + event.toLowerCase(Locale.ROOT).replace('_', ' ')
                        + ". Ask the owner to check the posting rules."));
    }

    @Transactional(readOnly = true)
    public Rules list() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        Map<String, PostingRuleStore.LedgerChoice> ledgers = new LinkedHashMap<>();
        store.systemLedgers().forEach(l -> ledgers.put(l.code(), l));
        List<RuleRow> rules = store.rules(tenantId);
        List<PostingRuleStore.RoleRow> roles = store.roles();
        List<EventView> events = new ArrayList<>();
        for (PostingRuleStore.EventRow e : store.events()) {
            List<RoleView> views = new ArrayList<>();
            for (PostingRuleStore.RoleRow r : roles.stream().filter(x -> x.event().equals(e.code())).toList()) {
                List<RuleRow> mine = rules.stream().filter(x -> x.event().equals(r.event()) && x.role().equals(r.role())).toList();
                RuleRow current = null;
                for (RuleRow x : mine) {
                    if (!x.from().isAfter(today) && (current == null || x.from().isAfter(current.from()) || (x.from().equals(current.from()) && x.own()))) {
                        current = x;
                    }
                }
                List<Step> upcoming = new ArrayList<>();
                List<Step> history = new ArrayList<>();
                for (RuleRow x : mine) {
                    if (x.from().isAfter(today)) {
                        upcoming.add(step(x, ledgers));
                    } else if (x != current) {
                        history.add(step(x, ledgers));
                    }
                }
                views.add(new RoleView(r.role(), r.label(), Arrays.asList(r.allowedKinds().split(",")), current == null ? null : step(current, ledgers), upcoming, history.reversed()));
            }
            events.add(new EventView(e.code(), e.label(), e.note(), views));
        }
        return new Rules(today, events, ledgers.values().stream().map(l -> new LedgerChoice(l.code(), l.name(), l.kind())).toList());
    }

    private static Step step(RuleRow r, Map<String, PostingRuleStore.LedgerChoice> ledgers) {
        var l = ledgers.get(r.ledgerCode());
        return new Step(r.id(), r.ledgerCode(), l == null ? r.ledgerCode() : l.name(), r.from(), r.own());
    }

    /** Adds the business's own rule: from the date on, this part of the document posts to the ledger. */
    @Transactional
    public Rules add(String event, String role, String ledgerCode, LocalDate from) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        var r = store.role(event == null ? "" : event, role == null ? "" : role).orElseThrow(() -> bad("ACCOUNTING_POSTING_ROLE_INVALID", "Choose a part of a document that has a rule.", "role"));
        var ledger = store.systemLedger(ledgerCode == null ? "" : ledgerCode).orElseThrow(() -> bad("ACCOUNTING_POSTING_LEDGER_INVALID", "Choose a ledger from the chart's list.", "ledgerCode"));
        if (!Arrays.asList(r.allowedKinds().split(",")).contains(ledger.kind())) {
            throw bad("ACCOUNTING_POSTING_LEDGER_KIND", r.label() + " can post only to a ledger of kind " + r.allowedKinds().replace(",", " or ").toLowerCase(Locale.ROOT) + ".", "ledgerCode");
        }
        if (from == null || from.isBefore(today)) {
            throw bad("ACCOUNTING_POSTING_DATE_PAST", "A rule starts today or later; posted vouchers never change.", "effectiveFrom");
        }
        if (from.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw bad("ACCOUNTING_POSTING_DATE_FAR", "A rule can start at most a year from now.", "effectiveFrom");
        }
        if (store.ownExists(tenantId, event, role, from)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_POSTING_DATE_TAKEN", "There is already a rule for this part starting on that day. Remove it first or pick another day.").setProperty("field", "effectiveFrom");
        }
        approvals.requireSecondPerson("SETTING_POSTING", "ADD|" + event + "|" + role + "|" + ledger.code() + "|" + from,
                r.label() + " of " + event.toLowerCase(Locale.ROOT).replace('_', ' ') + " posts to " + ledger.name() + " from " + from);
        UUID id = store.insert(tenantId, event, role, ledger.code(), from, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.POSTING_RULE, id, r.label() + " of " + event.toLowerCase(Locale.ROOT).replace('_', ' ') + " posts to " + ledger.name() + " from " + from)
                .after(Map.of("event", event, "role", role, "ledger", ledger.code(), "from", from.toString())));
        return list();
    }

    /** Removes a coming rule of the business (one that has not started); a started rule is history and stays. */
    @Transactional
    public Rules remove(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        RuleRow r = store.own(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_POSTING_RULE_NOT_FOUND", "This rule doesn't exist."));
        if (!r.from().isAfter(today)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_POSTING_RULE_STARTED", "This rule has already started, so it stays as history. Add a new rule instead.");
        }
        approvals.requireSecondPerson("SETTING_POSTING", "REMOVE|" + id, "Remove the posting rule for " + r.role().toLowerCase(Locale.ROOT).replace('_', ' ') + " from " + r.from());
        store.delete(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.POSTING_RULE, id, "Removed a coming posting rule for " + r.role().toLowerCase(Locale.ROOT).replace('_', ' '))
                .before(Map.of("event", r.event(), "role", r.role(), "ledger", r.ledgerCode(), "from", r.from().toString())));
        return list();
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
