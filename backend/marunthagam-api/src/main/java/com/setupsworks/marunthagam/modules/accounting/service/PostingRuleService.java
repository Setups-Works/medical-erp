package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.accounting.domain.PostingRole;
import com.setupsworks.marunthagam.modules.accounting.domain.PostingRule;
import com.setupsworks.marunthagam.modules.accounting.domain.SystemLedger;
import com.setupsworks.marunthagam.modules.accounting.dto.request.PostingRuleRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PostingRulesResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PostingRulesResponse.Step;
import com.setupsworks.marunthagam.modules.accounting.mapper.PostingRuleMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.PostingEventRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.PostingRoleRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.PostingRuleRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.SystemLedgerRepository;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posting rules (ACX-17): which system ledger each part of a document's voucher lands in, by code, effective-dated. The posters ask {@link #code} for the
 * rule in force on the document's date; no rule means the posting is refused (422 ACCOUNTING_POSTING_RULE_MISSING) rather than guessed. A business adds a rule
 * from today or a later date (never in the past, so no history is rewritten); vouchers already posted never change; a coming rule can be removed before it starts.
 * Rules of mine (confidence C): a ledger must be one of the chart's system ledgers of a kind the role allows; at most one rule per role and start date; at most a
 * year ahead.
 */
@Service
public class PostingRuleService {

    static final int MAX_DAYS_AHEAD = 366;
    private static final String GATE = "SETTING_POSTING";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final PostingRuleRepository rules;
    private final PostingEventRepository events;
    private final PostingRoleRepository roles;
    private final SystemLedgerRepository systemLedgers;
    private final PostingRuleMapper mapper;
    private final ApprovalGate approvals;
    private final AuditRecorder audit;
    private final Clock clock;

    PostingRuleService(PostingRuleRepository rules, PostingEventRepository events, PostingRoleRepository roles,
            SystemLedgerRepository systemLedgers, PostingRuleMapper mapper, ApprovalGate approvals, AuditRecorder audit,
            Clock clock) {
        this.rules = rules;
        this.events = events;
        this.roles = roles;
        this.systemLedgers = systemLedgers;
        this.mapper = mapper;
        this.approvals = approvals;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the posters call: the system ledger code for the part of the document on its date, or the refusal. It runs inside a document's own transaction. */
    @Transactional(readOnly = true)
    public String code(UUID tenantId, String event, String role, LocalDate on) {
        return rules.findCodeOn(tenantId, event, role, on).orElseThrow(() -> AccountingErrors.refused(
                "ACCOUNTING_POSTING_RULE_MISSING", "The books have no rule for where to post " + words(role)
                        + " of this " + words(event) + ". Ask the owner to check the posting rules."));
    }

    @Transactional(readOnly = true)
    public PostingRulesResponse list() {
        LocalDate today = today();
        List<SystemLedger> ledgers = systemLedgers.findAllByOrderBySortOrderAscNameAsc();
        Map<String, List<Step>> steps = steps(TenantContext.requireTenantId(), ledgers);
        Map<String, List<PostingRole>> byEvent = roles.findAllInOrder().stream()
                .collect(Collectors.groupingBy(PostingRole::getEvent));
        return new PostingRulesResponse(today,
                events.findAllByOrderBySortOrder().stream().map(e -> mapper.toEvent(e,
                        byEvent.getOrDefault(e.getCode(), List.of()).stream()
                                .map(r -> role(r, steps.getOrDefault(key(r.getEvent(), r.getRole()), List.of()), today))
                                .toList())).toList(),
                ledgers.stream().map(mapper::toLedger).toList());
    }

    /** Every rule per part of a document, oldest first; on the same day the business's own comes last, so it wins. */
    private Map<String, List<Step>> steps(UUID tenantId, List<SystemLedger> ledgers) {
        Map<String, String> names = new LinkedHashMap<>();
        ledgers.forEach(l -> names.put(l.getCode(), l.getName()));
        Map<String, List<Step>> steps = new LinkedHashMap<>();
        rules.findDefaults().forEach(r -> steps.computeIfAbsent(key(r.getEvent(), r.getRole()), k -> new ArrayList<>())
                .add(mapper.toStep(r, names.getOrDefault(r.getLedgerCode(), r.getLedgerCode()))));
        rules.findByTenantIdOrderByEffectiveFrom(tenantId)
                .forEach(r -> steps.computeIfAbsent(key(r.getEvent(), r.getRole()), k -> new ArrayList<>())
                        .add(mapper.toStep(r, names.getOrDefault(r.getLedgerCode(), r.getLedgerCode()))));
        steps.values().forEach(s -> s.sort(Comparator.comparing(Step::effectiveFrom)));
        return steps;
    }

    private PostingRulesResponse.Role role(PostingRole role, List<Step> steps, LocalDate today) {
        List<Step> started = steps.stream().filter(s -> !s.effectiveFrom().isAfter(today)).toList();
        List<Step> upcoming = steps.stream().filter(s -> s.effectiveFrom().isAfter(today)).toList();
        Step current = started.isEmpty() ? null : started.getLast();
        List<Step> history = started.isEmpty() ? List.of() : started.subList(0, started.size() - 1).reversed();
        return mapper.toRole(role, current, upcoming, history);
    }

    /** Adds the business's own rule: from the date on, this part of the document posts to the ledger. */
    @Transactional
    public PostingRulesResponse add(PostingRuleRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        LocalDate from = r.effectiveFrom();
        PostingRole role = r.event() == null || r.role() == null ? null
                : roles.findByKey(new PostingRole.Key(r.event(), r.role())).orElse(null);
        if (role == null) {
            throw AccountingErrors.invalid("ACCOUNTING_POSTING_ROLE_INVALID",
                    "Choose a part of a document that has a rule.", "role");
        }
        SystemLedger ledger = r.ledgerCode() == null ? null : systemLedgers.findByCode(r.ledgerCode()).orElse(null);
        if (ledger == null) {
            throw AccountingErrors.invalid("ACCOUNTING_POSTING_LEDGER_INVALID", "Choose a ledger from the chart's list.",
                    "ledgerCode");
        }
        if (!role.getAllowedKinds().contains(ledger.getKind())) {
            throw AccountingErrors.invalid("ACCOUNTING_POSTING_LEDGER_KIND", role.getLabel()
                    + " can post only to a ledger of kind "
                    + String.join(" or ", role.getAllowedKinds()).toLowerCase(Locale.ROOT) + ".", "ledgerCode");
        }
        if (from == null || from.isBefore(today)) {
            throw AccountingErrors.invalid("ACCOUNTING_POSTING_DATE_PAST",
                    "A rule starts today or later; posted vouchers never change.", "effectiveFrom");
        }
        if (from.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw AccountingErrors.invalid("ACCOUNTING_POSTING_DATE_FAR", "A rule can start at most a year from now.",
                    "effectiveFrom");
        }
        if (rules.existsByTenantIdAndEventAndRoleAndEffectiveFrom(tenantId, r.event(), r.role(), from)) {
            throw AccountingErrors.conflict("ACCOUNTING_POSTING_DATE_TAKEN",
                    "There is already a rule for this part starting on that day. Remove it first or pick another day.")
                    .setProperty("field", "effectiveFrom");
        }
        String what = role.getLabel() + " of " + words(r.event()) + " posts to " + ledger.getName() + " from " + from;
        approvals.requireSecondPerson(GATE, "ADD|" + r.event() + "|" + r.role() + "|" + ledger.getCode() + "|" + from,
                what);
        PostingRule rule = rules.saveAndFlush(new PostingRule(tenantId, r.event(), r.role(), ledger.getCode(), from,
                TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.POSTING_RULE, rule.getId(), what)
                .after(facts(rule)));
        return list();
    }

    /** Removes a coming rule of the business (one that has not started); a started rule is history and stays. */
    @Transactional
    public PostingRulesResponse remove(UUID id) {
        PostingRule rule = rules.findByTenantIdAndId(TenantContext.requireTenantId(), id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_POSTING_RULE_NOT_FOUND", "This rule doesn't exist."));
        if (rule.hasStarted(today())) {
            throw AccountingErrors.conflict("ACCOUNTING_POSTING_RULE_STARTED",
                    "This rule has already started, so it stays as history. Add a new rule instead.");
        }
        approvals.requireSecondPerson(GATE, "REMOVE|" + id,
                "Remove the posting rule for " + words(rule.getRole()) + " from " + rule.getEffectiveFrom());
        rules.delete(rule);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.POSTING_RULE, id,
                "Removed a coming posting rule for " + words(rule.getRole())).before(facts(rule)));
        return list();
    }

    private static Map<String, Object> facts(PostingRule rule) {
        return Map.of("event", rule.getEvent(), "role", rule.getRole(), "ledger", rule.getLedgerCode(),
                "from", rule.getEffectiveFrom().toString());
    }

    private static String key(String event, String role) {
        return event + "|" + role;
    }

    private static String words(String code) {
        return code.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
