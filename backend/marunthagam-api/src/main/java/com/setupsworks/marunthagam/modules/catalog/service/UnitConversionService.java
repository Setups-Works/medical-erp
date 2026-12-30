package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.UnitConversions;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.domain.UnitConversion;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateUnitConversionRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateUnitConversionRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitConversionListResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.UnitConversionResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.UnitConversionMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitConversionRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unit conversions (/masters/units/conversions, CAT-17): "1 box = 10 strips, 1 strip = 10 tablets". The controller checks
 * the permission. Rules (builder's, Prakalya to confirm): a unit converts into at most one smaller unit, so a chain is a
 * single path; the factor is above 1 with up to 3 decimals, and a fraction needs a smaller unit that allows decimals;
 * both units are active and of this business; chains never loop. A wrong conversion is removed (nothing uses one yet).
 * Audited; the factor is changed with If-Match = version.
 */
@Service
public class UnitConversionService implements UnitConversions {

    private static final String FROM_INDEX = "uq_unit_conversion_from";

    private final UnitConversionRepository conversions;
    private final UnitRepository units;
    private final UnitConversionMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    UnitConversionService(UnitConversionRepository conversions, UnitRepository units, UnitConversionMapper mapper,
            AuditRecorder audit, Clock clock) {
        this.conversions = conversions;
        this.units = units;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UnitConversionListResponse list() {
        List<UnitConversion> all = conversions.findAllWithUnits(TenantContext.requireTenantId());
        return new UnitConversionListResponse(all.stream().map(mapper::toResponse).toList(), chains(all));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> factor(UUID larger, UUID smaller) {
        Map<UUID, UnitConversion> byFrom = byLargerUnit(TenantContext.requireTenantId());
        BigDecimal product = BigDecimal.ONE;
        UUID at = larger;
        Set<UUID> seen = new HashSet<>();
        while (!at.equals(smaller)) {
            UnitConversion step = byFrom.get(at);
            if (step == null || !seen.add(at)) {
                return Optional.empty();
            }
            product = product.multiply(step.getFactor());
            at = step.getToUnit().getId();
        }
        return Optional.of(product);
    }

    @Transactional
    public UnitConversionResponse create(CreateUnitConversionRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        BigDecimal factor = factor(request.factor());
        if (request.fromUnitId().equals(request.toUnitId())) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_UNIT_CONVERSION_SAME_UNIT",
                    "Choose two different units.");
        }
        Unit from = unit(tenantId, request.fromUnitId());
        Unit to = unit(tenantId, request.toUnitId());
        if (!from.isActive() || !to.isActive()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_INACTIVE",
                    "Both units must be active. Make the unit active first.");
        }
        checkFraction(factor, to);
        if (conversions.fromTaken(tenantId, from.getId())) {
            throw exists(from.getName());
        }
        if (loops(tenantId, from.getId(), to.getId())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_CONVERSION_LOOP",
                    to.getName() + " already holds " + from.getName() + ", so this would go in a circle.");
        }
        UnitConversion added = add(new UnitConversion(tenantId, from, to, factor, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.UNIT_CONVERSION, added.getId(),
                "Added conversion " + describe(added)).after(auditValues(added)));
        return mapper.toResponse(added);
    }

    @Transactional
    public UnitConversionResponse update(UUID id, UpdateUnitConversionRequest request, long version) {
        UnitConversion conversion = conversions.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(UnitConversionService::notFound);
        if (conversion.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        BigDecimal factor = factor(request.factor());
        BigDecimal before = conversion.getFactor();
        if (before.compareTo(factor) == 0) {
            return mapper.toResponse(conversion); // nothing changed: no new version, no audit entry
        }
        checkFraction(factor, conversion.getToUnit());
        conversion.changeFactor(factor, userId(), clock.instant());
        conversions.saveAndFlush(conversion);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.UNIT_CONVERSION, id,
                "Changed conversion " + describe(conversion))
                .before(Map.of("factor", before.toPlainString()))
                .after(Map.of("factor", factor.toPlainString())));
        return mapper.toResponse(conversion);
    }

    @Transactional
    public void delete(UUID id) {
        UnitConversion conversion = conversions.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(UnitConversionService::notFound);
        Map<String, Object> before = auditValues(conversion);
        String summary = "Removed conversion " + describe(conversion);
        conversions.delete(conversion);
        conversions.flush();
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.UNIT_CONVERSION, id, summary).before(before));
    }

    // ---------------------------------------------------------------- rules

    /** The factor as typed: above 1, up to 11 whole digits and 3 decimals (numeric(14,3)). */
    private static BigDecimal factor(String text) {
        BigDecimal f;
        try {
            f = new BigDecimal(text.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw badFactor();
        }
        if (f.compareTo(BigDecimal.ONE) <= 0 || f.scale() > 3 || f.precision() - f.scale() > 11) {
            throw badFactor();
        }
        return f.setScale(3, RoundingMode.UNNECESSARY);
    }

    private static MarunthagamException badFactor() {
        return new MarunthagamException(ErrorKind.INVALID, "CATALOG_UNIT_CONVERSION_FACTOR",
                "Enter a number above 1, with up to 3 decimals.");
    }

    /** A part of a unit needs a smaller unit that can be counted in parts. */
    private static void checkFraction(BigDecimal factor, Unit smaller) {
        boolean fraction = factor.stripTrailingZeros().scale() > 0;
        if (fraction && !smaller.isAllowsDecimal()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_CONVERSION_FRACTION",
                    smaller.getName() + " is counted in whole numbers, so the factor must be a whole number.");
        }
    }

    /** True when {@code toUnitId} already leads (through smaller units) up to {@code fromUnitId}. */
    private boolean loops(UUID tenantId, UUID fromUnitId, UUID toUnitId) {
        Map<UUID, UnitConversion> byFrom = byLargerUnit(tenantId);
        UUID at = toUnitId;
        Set<UUID> seen = new HashSet<>();
        while (at != null && seen.add(at)) {
            if (at.equals(fromUnitId)) {
                return true;
            }
            UnitConversion step = byFrom.get(at);
            at = step == null ? null : step.getToUnit().getId();
        }
        return false;
    }

    private Map<UUID, UnitConversion> byLargerUnit(UUID tenantId) {
        Map<UUID, UnitConversion> byFrom = new HashMap<>();
        conversions.findAllWithUnits(tenantId).forEach(c -> byFrom.put(c.getFromUnit().getId(), c));
        return byFrom;
    }

    /** Every chain from a unit nothing converts into, down to the end, with step and total factors. */
    private List<UnitConversionListResponse.Chain> chains(List<UnitConversion> all) {
        Map<UUID, UnitConversion> byFrom = new LinkedHashMap<>();
        Set<UUID> belowSomething = new HashSet<>();
        all.forEach(c -> {
            byFrom.put(c.getFromUnit().getId(), c);
            belowSomething.add(c.getToUnit().getId());
        });
        List<UnitConversionListResponse.Chain> out = new ArrayList<>();
        for (UnitConversion start : all) {
            if (belowSomething.contains(start.getFromUnit().getId())) {
                continue;
            }
            List<UnitConversionResponse.ConversionUnit> path = new ArrayList<>();
            List<String> factors = new ArrayList<>();
            BigDecimal total = BigDecimal.ONE;
            path.add(mapper.toUnit(start.getFromUnit()));
            for (UnitConversion step = start; step != null; step = byFrom.get(step.getToUnit().getId())) {
                path.add(mapper.toUnit(step.getToUnit()));
                factors.add(mapper.factor(step.getFactor()));
                total = total.multiply(step.getFactor());
            }
            out.add(new UnitConversionListResponse.Chain(path, factors, mapper.factor(total)));
        }
        return out;
    }

    /** Writes at once, so a conversion another save added since the check is answered here. */
    private UnitConversion add(UnitConversion conversion) {
        try {
            return conversions.saveAndFlush(conversion);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(FROM_INDEX)) {
                throw exists(conversion.getFromUnit().getName());
            }
            throw e;
        }
    }

    private String describe(UnitConversion c) {
        return "1 " + c.getFromUnit().getName() + " = " + mapper.factor(c.getFactor()) + " " + c.getToUnit().getName();
    }

    private static Map<String, Object> auditValues(UnitConversion c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from", c.getFromUnit().getCode());
        m.put("to", c.getToUnit().getCode());
        m.put("factor", c.getFactor().toPlainString());
        return m;
    }

    private Unit unit(UUID tenantId, UUID id) {
        return units.findByTenantIdAndId(tenantId, id).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "CATALOG_UNIT_NOT_FOUND", "This unit doesn't exist."));
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException exists(String fromName) {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_UNIT_CONVERSION_EXISTS",
                fromName + " already has a conversion. Change or remove it first.");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_UNIT_CONVERSION_NOT_FOUND",
                "This conversion doesn't exist.");
    }
}
