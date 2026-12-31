package com.setupsworks.marunthagam.modules.catalog.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.domain.ScheduleRule;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateDrugScheduleRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugScheduleListResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugScheduleResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.DrugScheduleMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ScheduleRuleRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drug classification (/masters/schedules, CAT-03): the drug schedules (platform list) and what the pharmacy has
 * recorded about each: prescription required, register required, retention years and the source of the rule. Marunthagam
 * ships no values: they are statutory rules still to be confirmed (COMPLIANCE.md, R-18), so everything starts as "not
 * confirmed yet" and nothing enforces these values at the counter yet. The controller checks the permission. Audited;
 * updates are optimistic (If-Match = version, 0 while nothing is recorded).
 */
@Service
public class DrugScheduleService {

    private static final String SCHEDULE_LIST = "drug_schedule";
    private static final String RULE_KEY = "schedule_rule_pkey";

    private final ScheduleRuleRepository rules;
    private final ItemRepository items;
    private final LookupLists lookups;
    private final DrugScheduleMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    DrugScheduleService(ScheduleRuleRepository rules, ItemRepository items, LookupLists lookups,
            DrugScheduleMapper mapper, AuditRecorder audit, Clock clock) {
        this.rules = rules;
        this.items = items;
        this.lookups = lookups;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DrugScheduleListResponse list() {
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, ScheduleRule> recorded = recorded(tenantId);
        Map<String, Long> counts = itemCounts(tenantId);
        return new DrugScheduleListResponse(lookups.options(SCHEDULE_LIST).stream()
                .map(s -> mapper.toResponse(s.code(), s.label(), recorded.get(s.code()),
                        counts.getOrDefault(s.code(), 0L)))
                .toList(), counts.getOrDefault(null, 0L));
    }

    @Transactional
    public DrugScheduleResponse update(String rawCode, UpdateDrugScheduleRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        String code = rawCode.toUpperCase(Locale.ROOT);
        LookupLists.LookupItem schedule = lookups.options(SCHEDULE_LIST).stream().filter(s -> s.code().equals(code))
                .findFirst().orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                        "CATALOG_SCHEDULE_NOT_FOUND", "This drug schedule doesn't exist."));
        ScheduleRule rule = rules.findForUpdate(tenantId, code).orElse(null);
        if ((rule == null ? 0 : rule.getVersion()) != version) {
            throw conflict();
        }
        String source = request.source() == null || request.source().isBlank() ? null : request.source().trim();
        Map<String, Object> before = rule == null ? auditValues(null, null, null, null)
                : auditValues(rule.getRxRequired(), rule.getRegisterRequired(), rule.getRetentionYears(), rule.getSource());
        Map<String, Object> after = auditValues(request.rxRequired(), request.registerRequired(),
                request.retentionYears(), source);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        long itemCount = itemCounts(tenantId).getOrDefault(code, 0L);
        if (before.isEmpty()) {
            return mapper.toResponse(code, schedule.label(), rule, itemCount); // nothing changed: no new version, no audit
        }
        UUID by = TenantContext.userId().orElse(null);
        ScheduleRule next = rule == null ? new ScheduleRule(tenantId, code, by, clock.instant()) : rule;
        next.record(request.rxRequired(), request.registerRequired(), request.retentionYears(), source, by,
                clock.instant());
        ScheduleRule saved = save(next);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SCHEDULE_RULE,
                UUID.nameUUIDFromBytes((tenantId + ":" + code).getBytes(StandardCharsets.UTF_8)),
                "Changed the rules recorded for " + schedule.label()).before(before).after(after));
        return mapper.toResponse(code, schedule.label(), saved, itemCount);
    }

    /** Every schedule with what is recorded, for other modules: no medicine counts. */
    @Transactional(readOnly = true)
    public List<CatalogFacade.ScheduleRule> recordedRules() {
        Map<String, ScheduleRule> recorded = recorded(TenantContext.requireTenantId());
        return lookups.options(SCHEDULE_LIST).stream().map(s -> {
            ScheduleRule r = recorded.get(s.code());
            return r == null ? new CatalogFacade.ScheduleRule(s.code(), s.label(), null, null, null, null)
                    : new CatalogFacade.ScheduleRule(s.code(), s.label(), r.getRxRequired(), r.getRegisterRequired(),
                            r.getRetentionYears(), r.getSource());
        }).toList();
    }

    /** Writes at once, so the first values another person recorded since the check are answered here. */
    private ScheduleRule save(ScheduleRule rule) {
        try {
            return rules.saveAndFlush(rule);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(RULE_KEY)) {
                throw conflict();
            }
            throw e;
        }
    }

    private Map<String, ScheduleRule> recorded(UUID tenantId) {
        return rules.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(ScheduleRule::getScheduleCode, Function.identity()));
    }

    /** Medicines per schedule code; the null key is those with no schedule yet. */
    private Map<String, Long> itemCounts(UUID tenantId) {
        Map<String, Long> counts = new HashMap<>();
        items.countBySchedule(tenantId).forEach(c -> counts.put(c.getCode(), c.getTotal()));
        return counts;
    }

    private static Map<String, Object> auditValues(Boolean rxRequired, Boolean registerRequired,
            Integer retentionYears, String source) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rxRequired", rxRequired);
        m.put("registerRequired", registerRequired);
        m.put("retentionYears", retentionYears);
        m.put("source", source);
        return m;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
