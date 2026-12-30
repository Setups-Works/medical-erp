package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.OptimisticLock;

/** A kit sold as one line and made of medicines (CAT-26). Never deleted, only made inactive. */
@Entity
@Table(name = "item_bundle")
public class Bundle extends TenantScopedEntity {

    private String code;

    @Column(nullable = false)
    private String name;

    private String barcode;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** The key the create request carried, so a repeat of it finds this bundle. */
    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    /**
     * Ordered by the line number, not mapped as an indexed list on purpose: Hibernate then replaces all rows of a changed
     * list. Updating them in place would break the "each medicine once" key when two lines swap.
     */
    @ElementCollection
    @OptimisticLock(excluded = true) // else writing a new row's lines raises its version to 1
    @CollectionTable(name = "item_bundle_line", joinColumns = @JoinColumn(name = "bundle_id"))
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<BundleLine> lines = new ArrayList<>();

    /** The name as {@code ux_item_bundle_name} compares it; for queries only, empty on a bundle not read back yet. */
    @Formula("lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))")
    private String nameKey;

    protected Bundle() {
    }

    /** A new bundle is active. {@code code}, {@code barcode} and {@code idempotencyKey} may be null. */
    public Bundle(UUID tenantId, String code, String name, String barcode, UUID idempotencyKey, List<BundleLine> lines,
            UUID by, Instant now) {
        super(tenantId, by, now);
        this.code = code;
        this.name = name;
        this.barcode = barcode;
        this.active = true;
        this.idempotencyKey = idempotencyKey;
        this.lines.addAll(lines);
    }

    /** The header. Call it for every change, also one of the lines only: it always raises the version. */
    public void change(String code, String name, String barcode, boolean active, UUID by, Instant now) {
        this.code = code;
        this.name = name;
        this.barcode = barcode;
        this.active = active;
        touched(by, now);
    }

    public void replaceLines(List<BundleLine> replacement) {
        this.lines.clear();
        this.lines.addAll(replacement);
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getBarcode() {
        return barcode;
    }

    public boolean isActive() {
        return active;
    }

    public List<BundleLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
