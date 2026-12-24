package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.UnitConversions;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitConversionStore;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitConversionStore.Row;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unit conversions (/masters/units/conversions, CAT-17): "1 box = 10 strips, 1 strip = 10 tablets". Read needs
 * {@code catalog.item.view}, change needs {@code catalog.item.manage}. Rules (builder's, Prakalya to confirm): a unit
 * converts into at most one smaller unit, so a chain is a single path; the factor is above 1 with up to 3 decimals, and
 * a fraction needs a smaller unit that allows decimals; both units are active and of this business; chains never loop.
 * A wrong conversion is removed (nothing uses one yet). Audited; the factor is changed with If-Match = version.
 */
@Service
public class UnitConversionService implements UnitConversions {

    private final UnitConversionStore store;
    private final UnitStore units;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    UnitConversionService(UnitConversionStore store, UnitStore units, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.units = units;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record ConversionUnit(UUID id, String code, String name) {
    }

    public record UnitConversion(UUID id, ConversionUnit fromUnit, ConversionUnit toUnit, String factor,
            Instant updatedAt, long version) {
    }

    /** One chain from its largest unit down, with the factor of each step and from the first to the last unit. */
    public record UnitConversionChain(List<ConversionUnit> units, List<String> factors, String total) {
    }

    public record UnitConversionList(List<UnitConversion> items, List<UnitConversionChain> chains) {
    }

    @Transactional(readOnly = true)
    public UnitConversionList list() {
        permissions.require(ItemListService.VIEW);
        List<Row> rows = store.all(TenantContext.requireTenantId());
        return new UnitConversionList(rows.stream().map(UnitConversionService::view).toList(), chains(rows));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> factor(UUID larger, UUID smaller) {
        Map<UUID, Row> byFrom = new HashMap<>();
        store.all(TenantContext.requireTenantId()).forEach(r -> byFrom.put(r.fromId(), r));
        BigDecimal product = BigDecimal.ONE;
        UUID at = larger;
        Set<UUID> seen = new HashSet<>();
        while (!at.equals(smaller)) {
            Row step = byFrom.get(at);
            if (step == null || !seen.add(at)) {
                return Optional.empty();
            }
            product = product.multiply(step.factor());
            at = step.toId();
        }
        return Optional.of(product);
    }

    @Transactional
    public UnitConversion create(UUID fromUnitId, UUID toUnitId, String factorText) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        BigDecimal factor = factor(factorText);
        if (fromUnitId.equals(toUnitId)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_UNIT_CONVERSION_SAME_UNIT",
                    "Choose two different units.");
        }
        UnitStore.Row from = unit(tenantId, fromUnitId);
        UnitStore.Row to = unit(tenantId, toUnitId);
        if (!from.values().active() || !to.values().active()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_INACTIVE",
                    "Both units must be active. Make the unit active first.");
        }
        checkFraction(factor, to);
        if (store.fromTaken(tenantId, fromUnitId)) {
            throw exists(from.values().name());
        }
        if (loops(tenantId, fromUnitId, toUnitId)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_CONVERSION_LOOP",
                    to.values().name() + " already holds " + from.values().name() + ", so this would go in a circle.");
        }
        UUID id;
        try {
            id = store.insert(tenantId, fromUnitId, toUnitId, factor, TenantContext.userId().orElse(null),
                    clock.instant());
        } catch (DuplicateKeyException e) {
            throw exists(from.values().name()); // another save took it between the check and the insert
        }
        Map<String, Object> after = auditValues(from.values().code(), to.values().code(), factor);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.UNIT_CONVERSION, id, "Added conversion "
                + describe(from.values().name(), to.values().name(), factor)).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(UnitConversionService::notFound));
    }

    @Transactional
    public UnitConversion update(UUID id, String factorText, long version) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = store.find(tenantId, id, true).orElseThrow(UnitConversionService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        BigDecimal factor = factor(factorText);
        if (current.factor().compareTo(factor) == 0) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        checkFraction(factor, unit(tenantId, current.toId()));
        store.updateFactor(tenantId, id, factor, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.UNIT_CONVERSION, id,
                "Changed conversion " + describe(current.fromName(), current.toName(), factor))
                .before(Map.of("factor", current.factor().toPlainString()))
                .after(Map.of("factor", factor.toPlainString())));
        return view(store.find(tenantId, id, false).orElseThrow(UnitConversionService::notFound));
    }

    @Transactional
    public void delete(UUID id) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = store.find(tenantId, id, true).orElseThrow(UnitConversionService::notFound);
        store.delete(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.UNIT_CONVERSION, id, "Removed conversion "
                + describe(current.fromName(), current.toName(), current.factor()))
                .before(auditValues(current.fromCode(), current.toCode(), current.factor())));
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
        return f.setScale(3, java.math.RoundingMode.UNNECESSARY);
    }

    private static MarunthagamException badFactor() {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_UNIT_CONVERSION_FACTOR",
                "Enter a number above 1, with up to 3 decimals.");
    }

    /** A part of a unit needs a smaller unit that can be counted in parts. */
    private static void checkFraction(BigDecimal factor, UnitStore.Row smaller) {
        boolean fraction = factor.stripTrailingZeros().scale() > 0;
        if (fraction && !smaller.values().allowsDecimal()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_CONVERSION_FRACTION",
                    smaller.values().name() + " is counted in whole numbers, so the factor must be a whole number.");
        }
    }

    /** True when {@code toUnitId} already leads (through smaller units) up to {@code fromUnitId}. */
    private boolean loops(UUID tenantId, UUID fromUnitId, UUID toUnitId) {
        Map<UUID, UUID> next = new HashMap<>();
        store.all(tenantId).forEach(r -> next.put(r.fromId(), r.toId()));
        UUID at = toUnitId;
        Set<UUID> seen = new HashSet<>();
        while (at != null && seen.add(at)) {
            if (at.equals(fromUnitId)) {
                return true;
            }
            at = next.get(at);
        }
        return false;
    }

    // ---------------------------------------------------------------- views

    /** Every chain from a unit nothing converts into, down to the end, with step and total factors. */
    private static List<UnitConversionChain> chains(List<Row> rows) {
        Map<UUID, Row> byFrom = new LinkedHashMap<>();
        Set<UUID> belowSomething = new HashSet<>();
        rows.forEach(r -> {
            byFrom.put(r.fromId(), r);
            belowSomething.add(r.toId());
        });
        List<UnitConversionChain> out = new ArrayList<>();
        for (Row start : rows) {
            if (belowSomething.contains(start.fromId())) {
                continue;
            }
            List<ConversionUnit> path = new ArrayList<>();
            List<String> factors = new ArrayList<>();
            BigDecimal total = BigDecimal.ONE;
            path.add(new ConversionUnit(start.fromId(), start.fromCode(), start.fromName()));
            for (Row step = start; step != null; step = byFrom.get(step.toId())) {
                path.add(new ConversionUnit(step.toId(), step.toCode(), step.toName()));
                factors.add(text(step.factor()));
                total = total.multiply(step.factor());
            }
            out.add(new UnitConversionChain(path, factors, text(total)));
        }
        return out;
    }

    private static UnitConversion view(Row r) {
        return new UnitConversion(r.id(), new ConversionUnit(r.fromId(), r.fromCode(), r.fromName()),
                new ConversionUnit(r.toId(), r.toCode(), r.toName()), text(r.factor()), r.updatedAt(), r.version());
    }

    /** Exact text without trailing zeros: 10, 2.5, 100. */
    private static String text(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static String describe(String from, String to, BigDecimal factor) {
        return "1 " + from + " = " + text(factor) + " " + to;
    }

    private static Map<String, Object> auditValues(String fromCode, String toCode, BigDecimal factor) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from", fromCode);
        m.put("to", toCode);
        m.put("factor", factor.toPlainString());
        return m;
    }

    private UnitStore.Row unit(UUID tenantId, UUID id) {
        return units.find(tenantId, id, false).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "CATALOG_UNIT_NOT_FOUND", "This unit doesn't exist."));
    }

    private static MarunthagamException exists(String fromName) {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_UNIT_CONVERSION_EXISTS",
                fromName + " already has a conversion. Change or remove it first.");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_UNIT_CONVERSION_NOT_FOUND",
                "This conversion doesn't exist.");
    }
}
