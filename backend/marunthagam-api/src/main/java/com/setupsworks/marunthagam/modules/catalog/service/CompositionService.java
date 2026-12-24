package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltStore;
import com.setupsworks.marunthagam.modules.catalog.repository.SaltStore.NewLine;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compositions (/masters/salts, CAT-15): a set of salts, each with a strength and unit, for example Paracetamol 650 mg +
 * Caffeine 50 mg. The same composition is never stored twice: its identity is the sorted salt : strength : unit of every
 * line (the unique {@code composition_key}), so line order and trailing zeros don't matter. Created and made inactive,
 * not edited: the lines are the composition. Read needs {@code catalog.item.view}, change {@code catalog.item.manage}.
 */
@Service
public class CompositionService {

    /** A sanity limit on salts in one composition, not a pharmacy rule. */
    public static final int MAX_LINES = 10;

    private final SaltStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CompositionService(SaltStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record CompositionLine(UUID saltId, String saltName, String strength, String unit, String unitLabel) {
    }

    /** {@code name} is the lines in words, by salt name: "Caffeine 50 mg + Paracetamol 650 mg". */
    public record Composition(UUID id, String name, List<CompositionLine> lines, boolean active, Instant updatedAt,
            long version) {
    }

    public record CompositionPage(List<Composition> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NewLineRequest(UUID saltId, BigDecimal strength, String unit) {
    }

    @Transactional(readOnly = true)
    public CompositionPage list(String q, Boolean active, int page, int size) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = q == null || q.isBlank() ? null : SaltService.tidy(q);
        long offset = (long) page * size;
        SaltStore.Page<SaltStore.CompositionRow> rows = store.compositions(tenantId, term, active,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new CompositionPage(rows.rows().stream().map(CompositionService::view).toList(), page, size,
                rows.total(), totalPages);
    }

    @Transactional
    public Composition create(List<NewLineRequest> lines) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_COMPOSITION_LINES_INVALID",
                    "Add between 1 and " + MAX_LINES + " salts.");
        }
        Set<UUID> seen = new HashSet<>();
        for (NewLineRequest l : lines) {
            if (!seen.add(l.saltId())) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_COMPOSITION_DUPLICATE_SALT",
                        "Each salt can appear once. Remove the repeated salt.");
            }
        }
        Set<String> units = store.units().stream().map(u -> u[0]).collect(Collectors.toSet());
        Map<UUID, SaltStore.SaltRow> salts = store.saltsByIds(tenantId, List.copyOf(seen));
        List<NewLine> checked = lines.stream().map(l -> {
            String unit = l.unit().trim().toUpperCase(java.util.Locale.ROOT);
            if (!units.contains(unit)) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_COMPOSITION_UNIT_UNKNOWN",
                        "Choose a unit from the list.");
            }
            if (l.strength().signum() <= 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_COMPOSITION_STRENGTH_INVALID",
                        "Strength must be more than zero.");
            }
            SaltStore.SaltRow salt = salts.get(l.saltId());
            if (salt == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_SALT_NOT_FOUND", "This salt doesn't exist.");
            }
            if (!salt.active()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SALT_INACTIVE",
                        salt.name() + " is inactive. Make it active or remove it.");
            }
            return new NewLine(l.saltId(), l.strength(), unit);
        }).toList();

        String key = key(checked);
        if (store.compositionIdByKey(tenantId, key).isPresent()) {
            throw exists();
        }
        UUID id;
        try {
            id = store.insertComposition(tenantId, key, checked, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw exists(); // another save added it between the check and the insert
        }
        Composition created = view(store.composition(tenantId, id, false).orElseThrow(CompositionService::notFound));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMPOSITION, id, "Added composition " + created.name())
                .after(Map.of("composition", created.name())));
        return created;
    }

    @Transactional
    public Composition setActive(UUID id, boolean active, long version) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        SaltStore.CompositionRow current = store.composition(tenantId, id, true)
                .orElseThrow(CompositionService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (current.active() == active) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        if (active) {
            Map<UUID, SaltStore.SaltRow> salts = store.saltsByIds(tenantId,
                    current.lines().stream().map(SaltStore.LineRow::saltId).toList());
            if (salts.values().stream().anyMatch(s -> !s.active())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_COMPOSITION_SALT_INACTIVE",
                        "One of its salts is inactive. Make that salt active first.");
            }
        }
        store.setCompositionActive(tenantId, id, active, TenantContext.userId().orElse(null), clock.instant());
        Composition updated = view(store.composition(tenantId, id, false).orElseThrow(CompositionService::notFound));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMPOSITION, id,
                "Changed composition " + updated.name()).before(Map.of("active", !active))
                .after(Map.of("active", active)));
        return updated;
    }

    /** Sorted by salt id, then salt : strength (no trailing zeros) : unit; the same lines always give the same key. */
    static String key(List<NewLine> lines) {
        return lines.stream().sorted(Comparator.comparing(l -> l.saltId().toString()))
                .map(l -> l.saltId() + ":" + l.strength().stripTrailingZeros().toPlainString() + ":" + l.unitCode())
                .collect(Collectors.joining("|"));
    }

    private static Composition view(SaltStore.CompositionRow r) {
        List<CompositionLine> lines = r.lines().stream().map(l -> new CompositionLine(l.saltId(), l.saltName(),
                plain(l.strength()), l.unitCode(), l.unitLabel())).toList();
        String name = lines.stream().map(l -> l.saltName() + " " + l.strength() + " " + l.unitLabel())
                .collect(Collectors.joining(" + "));
        return new Composition(r.id(), name, lines, r.active(), r.updatedAt(), r.version());
    }

    private static String plain(BigDecimal n) {
        return n.stripTrailingZeros().toPlainString();
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_COMPOSITION_NOT_FOUND",
                "This composition doesn't exist.");
    }

    private static MarunthagamException exists() {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_COMPOSITION_EXISTS",
                "This composition is already in the list.");
    }
}
