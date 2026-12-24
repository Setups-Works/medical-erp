package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.ScheduleRuleStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ScheduleRuleStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drug classification (/masters/schedules, CAT-03): the drug schedules (platform list) and what the pharmacy has
 * recorded about each: prescription required, register required, retention years and the source of the rule. Marunthagam
 * ships no values: they are statutory rules still to be confirmed (COMPLIANCE.md, R-18), so everything starts as "not
 * confirmed yet" and nothing enforces these values at the counter yet. Needs {@code catalog.schedule.manage} (OW PH).
 * Audited; updates are optimistic (If-Match = version, 0 while nothing is recorded).
 */
@Service
public class ScheduleRuleService {

    public static final String MANAGE = "catalog.schedule.manage";

    private final ScheduleRuleStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ScheduleRuleService(ScheduleRuleStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code version} is 0 while nothing is recorded; null values are "not confirmed yet". */
    public record DrugSchedule(String code, String label, Boolean rxRequired, Boolean registerRequired,
            Integer retentionYears, String source, long itemCount, Instant updatedAt, long version) {
    }

    /** {@code unclassifiedItemCount}: medicines with no schedule yet. */
    public record DrugScheduleList(List<DrugSchedule> items, long unclassifiedItemCount) {
    }

    /** The whole set of recorded values (PUT); text is already trimmed by the controller, blank = null. */
    public record ScheduleRuleChange(Boolean rxRequired, Boolean registerRequired, Integer retentionYears,
            String source, long version) {
    }

    @Transactional(readOnly = true)
    public DrugScheduleList list() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new DrugScheduleList(store.list(tenantId).stream().map(ScheduleRuleService::view).toList(),
                store.unclassifiedItems(tenantId));
    }

    @Transactional
    public DrugSchedule update(String code, ScheduleRuleChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        ScheduleRuleStore.Row current = store.find(tenantId, code, true).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "CATALOG_SCHEDULE_NOT_FOUND", "This drug schedule doesn't exist."));
        if (current.version() != c.version()) {
            throw conflict();
        }
        Values next = new Values(c.rxRequired(), c.registerRequired(), c.retentionYears(), c.source());
        Map<String, Object> before = auditValues(current.values());
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        try {
            if (current.version() == 0) {
                store.insert(tenantId, code, next, userId, clock.instant());
            } else {
                store.update(tenantId, code, next, userId, clock.instant());
            }
        } catch (DuplicateKeyException e) {
            throw conflict(); // someone recorded the first values between the read and the insert
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SCHEDULE_RULE, UUID.nameUUIDFromBytes(
                (tenantId + ":" + code).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                "Changed the rules recorded for " + current.label()).before(before).after(after));
        return view(store.find(tenantId, code, false).orElseThrow());
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rxRequired", v.rxRequired());
        m.put("registerRequired", v.registerRequired());
        m.put("retentionYears", v.retentionYears());
        m.put("source", v.source());
        return m;
    }

    private static DrugSchedule view(ScheduleRuleStore.Row r) {
        Values v = r.values();
        return new DrugSchedule(r.code(), r.label(), v.rxRequired(), v.registerRequired(), v.retentionYears(),
                v.source(), r.itemCount(), r.updatedAt(), r.version());
    }
}
