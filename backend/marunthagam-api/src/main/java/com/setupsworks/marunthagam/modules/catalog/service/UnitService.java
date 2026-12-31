package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateUnitRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateUnitRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.UnitMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitSpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Unit master (/masters/units, CAT-17): the units stock is counted and sold in, and whether a quantity in one may
 * have decimals. The controller checks the permission. The code is stored upper-case and is unique per tenant; the name
 * is unique per tenant ignoring case and extra spaces. Never deleted, only made inactive. Audited; updates are
 * optimistic (If-Match = version).
 */
@Service
public class UnitService {

    private static final int CODE_MAX = 10;
    private static final String CODE_INDEX = "uq_unit_tenant_code";
    private static final String NAME_INDEX = "ux_unit_tenant_name";

    private final UnitRepository units;
    private final UnitMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    UnitService(UnitRepository units, UnitMapper mapper, AuditRecorder audit, Clock clock) {
        this.units = units;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UnitPageResponse list(String q, Boolean active, int page, int size) {
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        Page<Unit> found = units.findAll(UnitSpecifications.matching(TenantContext.requireTenantId(), term, active),
                Paging.at(page, size));
        return new UnitPageResponse(found.getContent().stream().map(mapper::toResponse).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public UnitResponse create(CreateUnitRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String code = normaliseCode(request.code());
        String name = SearchText.tidy(request.name());
        checkFree(tenantId, code, name, UUID.randomUUID());
        return mapper.toResponse(add(tenantId, code, name, request.allowsDecimal()));
    }

    @Transactional
    public UnitResponse update(UUID id, UpdateUnitRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        Unit unit = units.findForUpdate(tenantId, id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_UNIT_NOT_FOUND",
                        "This unit doesn't exist."));
        if (unit.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String code = normaliseCode(request.code());
        String name = SearchText.tidy(request.name());
        Map<String, Object> before = auditValues(unit.getCode(), unit.getName(), unit.isAllowsDecimal(),
                unit.isActive());
        Map<String, Object> after = auditValues(code, name, request.allowsDecimal(), request.active());
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        if (before.isEmpty()) {
            return mapper.toResponse(unit); // nothing changed: no new version, no audit entry
        }
        checkFree(tenantId, code, name, id);
        unit.change(code, name, request.allowsDecimal(), request.active(), userId(), clock.instant());
        save(unit);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.UNIT, id, "Changed unit " + name)
                .before(before).after(after));
        return mapper.toResponse(unit);
    }

    /**
     * The unit a medicine names, by name or code, inside that medicine's transaction; when there is none, a new
     * whole-number one with a code made from the name.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Unit findOrAdd(String rawName) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(rawName);
        String letters = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (letters.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_UNIT_NAME_INVALID",
                    "Use letters or digits in the unit name.");
        }
        List<Unit> existing = units.findByNameOrCode(tenantId, name);
        if (!existing.isEmpty()) {
            Unit unit = existing.getFirst();
            if (!unit.isActive()) {
                throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_UNIT_INACTIVE",
                        unit.getName() + " is in your list but inactive. Make it active first, or choose another.");
            }
            return unit;
        }
        for (int n = 1; n <= 99; n++) {
            // The code may belong to a unit with another name: STRIP, then STRIP2, STRIP3...
            String suffix = n == 1 ? "" : String.valueOf(n);
            String code = letters.substring(0, Math.min(letters.length(), CODE_MAX - suffix.length())) + suffix;
            if (!units.codeTaken(tenantId, code, UUID.randomUUID())) {
                return add(tenantId, code, name, false);
            }
        }
        throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_CODE_TAKEN",
                "Add this unit under Units first: its short code is already used.");
    }

    private Unit add(UUID tenantId, String code, String name, boolean allowsDecimal) {
        Unit unit = save(new Unit(tenantId, code, name, allowsDecimal, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.UNIT, unit.getId(), "Added unit " + name)
                .after(auditValues(code, name, allowsDecimal, true)));
        return unit;
    }

    /** Writes at once, so a code or name another save took since the check is answered here. */
    private Unit save(Unit unit) {
        try {
            return units.saveAndFlush(unit);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(CODE_INDEX)) {
                throw codeTaken();
            }
            if (cause.contains(NAME_INDEX)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private void checkFree(UUID tenantId, String code, String name, UUID exceptId) {
        if (units.codeTaken(tenantId, code, exceptId)) {
            throw codeTaken();
        }
        if (units.nameTaken(tenantId, name, exceptId)) {
            throw nameTaken();
        }
    }

    private static String normaliseCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private static Map<String, Object> auditValues(String code, String name, boolean allowsDecimal, boolean active) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("name", name);
        m.put("allowsDecimal", allowsDecimal);
        m.put("active", active);
        return m;
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException codeTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_CODE_TAKEN", "Another unit already has this code.");
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_NAME_TAKEN", "A unit with this name already exists.");
    }
}
