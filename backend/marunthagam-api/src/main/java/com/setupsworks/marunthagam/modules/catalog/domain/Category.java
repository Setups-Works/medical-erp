package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A medicine category or therapeutic class (CAT-06): a two-level tree per kind, one table. The kind and the parent never
 * change. Never deleted, only made inactive.
 */
@Entity
@Table(name = "item_category")
public class Category extends TenantScopedEntity {

    /** Between a group and the one under it. */
    public static final String PATH = " > ";

    @Column(nullable = false, updatable = false)
    private String kind;

    /** Null for a top-level group. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", updatable = false)
    private Category parent;

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Only on medicine categories, never on a therapeutic class. */
    @Column(name = "max_discount_pct", precision = 5, scale = 2)
    private BigDecimal maxDiscountPct;

    protected Category() {
    }

    /** A new group is active. */
    public Category(UUID tenantId, String kind, Category parent, String name, BigDecimal maxDiscountPct, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.kind = kind;
        this.parent = parent;
        this.name = name;
        this.active = true;
        this.maxDiscountPct = twoDecimals(maxDiscountPct);
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(String name, boolean active, BigDecimal maxDiscountPct, UUID by, Instant now) {
        this.name = name;
        this.active = active;
        this.maxDiscountPct = twoDecimals(maxDiscountPct);
        touched(by, now);
    }

    /** As the column keeps it, so the answer to a save reads 5.00 like the next read. */
    private static BigDecimal twoDecimals(BigDecimal percent) {
        return percent == null ? null : percent.setScale(2, RoundingMode.HALF_UP);
    }

    public String getKind() {
        return kind;
    }

    public Category getParent() {
        return parent;
    }

    /** Unique, unlike the name alone: "Parent > Name" for a group under another. */
    public String path() {
        return parent == null ? name : parent.getName() + PATH + name;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    public BigDecimal getMaxDiscountPct() {
        return maxDiscountPct;
    }
}
