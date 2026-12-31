package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.OptimisticLock;

/**
 * A set of salts with a strength and unit each (CAT-15). The lines are the composition: only {@code active} changes. The
 * unique key keeps the same set from being stored twice.
 */
@Entity
@Table(name = "composition")
public class Composition extends TenantScopedEntity {

    @Column(name = "composition_key", nullable = false, updatable = false, columnDefinition = "text")
    private String key;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @ElementCollection
    @OptimisticLock(excluded = true) // else writing a new row's lines raises its version to 1
    @CollectionTable(name = "composition_line", joinColumns = @JoinColumn(name = "composition_id"))
    @BatchSize(size = 200)
    private List<CompositionLine> lines = new ArrayList<>();

    protected Composition() {
    }

    public Composition(UUID tenantId, List<CompositionLine> lines, UUID by, Instant now) {
        super(tenantId, by, now);
        this.key = keyOf(lines);
        this.active = true;
        this.lines.addAll(lines);
    }

    /** Sorted by salt id, then salt : strength (no trailing zeros) : unit; the same lines always give the same key. */
    public static String keyOf(List<CompositionLine> lines) {
        return lines.stream().sorted(Comparator.comparing(l -> l.getSalt().getId().toString()))
                .map(l -> l.getSalt().getId() + ":" + l.getStrength().stripTrailingZeros().toPlainString() + ":"
                        + l.getUnitCode())
                .collect(Collectors.joining("|"));
    }

    /** Call it only for a real change: it always raises the version. */
    public void setActive(boolean active, UUID by, Instant now) {
        this.active = active;
        touched(by, now);
    }

    public boolean isActive() {
        return active;
    }

    public List<CompositionLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
