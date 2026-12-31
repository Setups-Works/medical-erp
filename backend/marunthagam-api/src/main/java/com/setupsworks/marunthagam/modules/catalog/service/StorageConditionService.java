package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.StorageCondition;
import com.setupsworks.marunthagam.modules.catalog.dto.request.StorageConditionRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.StorageConditionResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.StorageConditionMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.StorageConditionRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Storage conditions (/masters/categories, CAT-06): a name, an optional temperature range in °C and whether it is a
 * cold-chain condition. The controller checks the permission. Made inactive, never deleted; audited; optimistic updates.
 */
@Service
public class StorageConditionService {

    private static final String NAME_INDEX = "ux_storage_condition_name";

    private final StorageConditionRepository conditions;
    private final StorageConditionMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    StorageConditionService(StorageConditionRepository conditions, StorageConditionMapper mapper, AuditRecorder audit,
            Clock clock) {
        this.conditions = conditions;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<StorageConditionResponse> list(Boolean active) {
        UUID tenantId = TenantContext.requireTenantId();
        List<StorageCondition> found = active == null ? conditions.findAllByName(tenantId)
                : conditions.findByStatus(tenantId, active);
        return found.stream().map(mapper::toResponse).toList();
    }

    @Transactional
    public StorageConditionResponse create(StorageConditionRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(request);
        String name = request.name().trim();
        if (conditions.nameTaken(tenantId, name, UUID.randomUUID())) {
            throw nameTaken();
        }
        StorageCondition condition = save(new StorageCondition(tenantId, name, request.minTempC(), request.maxTempC(),
                request.coldChain(), isActive(request), userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STORAGE_CONDITION, condition.getId(),
                "Added storage condition " + name).after(auditValues(request)));
        return mapper.toResponse(condition);
    }

    @Transactional
    public StorageConditionResponse update(UUID id, StorageConditionRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        StorageCondition condition = conditions.findForUpdate(tenantId, id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_STORAGE_NOT_FOUND",
                        "This storage condition doesn't exist."));
        if (condition.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        checkRange(request);
        String name = request.name().trim();
        Map<String, Object> before = auditValues(condition.getName(), condition.getMinTempC(),
                condition.getMaxTempC(), condition.isColdChain(), condition.isActive());
        Map<String, Object> after = auditValues(request);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return mapper.toResponse(condition); // nothing changed: no new version, no audit entry
        }
        if (conditions.nameTaken(tenantId, name, id)) {
            throw nameTaken();
        }
        condition.change(name, request.minTempC(), request.maxTempC(), request.coldChain(), isActive(request),
                userId(), clock.instant());
        save(condition);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STORAGE_CONDITION, id,
                "Changed storage condition " + name).before(before).after(after));
        return mapper.toResponse(condition);
    }

    /** Writes at once, so a name another save took since the check is answered here. */
    private StorageCondition save(StorageCondition condition) {
        try {
            return conditions.saveAndFlush(condition);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(NAME_INDEX)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private static void checkRange(StorageConditionRequest r) {
        if (r.minTempC() != null && r.maxTempC() != null && r.minTempC().compareTo(r.maxTempC()) > 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_STORAGE_RANGE_INVALID",
                    "The lowest temperature can't be above the highest.");
        }
    }

    private static boolean isActive(StorageConditionRequest r) {
        return r.active() == null || r.active();
    }

    private static Map<String, Object> auditValues(StorageConditionRequest r) {
        return auditValues(r.name().trim(), r.minTempC(), r.maxTempC(), r.coldChain(), isActive(r));
    }

    private static Map<String, Object> auditValues(String name, BigDecimal minTempC, BigDecimal maxTempC,
            boolean coldChain, boolean active) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("minTempC", plain(minTempC));
        m.put("maxTempC", plain(maxTempC));
        m.put("coldChain", coldChain);
        m.put("active", active);
        return m;
    }

    private static String plain(BigDecimal n) {
        return n == null ? null : n.stripTrailingZeros().toPlainString();
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_STORAGE_NAME_TAKEN",
                "A storage condition with this name already exists.");
    }
}
