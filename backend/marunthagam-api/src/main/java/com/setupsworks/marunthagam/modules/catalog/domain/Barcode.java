package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One barcode of a medicine (CAT-04), unique in the business. Removed for real; only an item merge moves it. */
@Entity
@Table(name = "barcode")
public class Barcode extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(nullable = false, updatable = false)
    private String code;

    /** A kind of {@link BarcodeRules}. */
    @Column(nullable = false, updatable = false)
    private String kind;

    protected Barcode() {
    }

    public Barcode(Item item, String code, String kind, UUID by, Instant now) {
        super(item.getTenantId(), by, now);
        this.item = item;
        this.code = code;
        this.kind = kind;
    }

    /** To the medicine that survives a merge. */
    public void moveTo(Item survivor, UUID by, Instant now) {
        this.item = survivor;
        touched(by, now);
    }

    public Item getItem() {
        return item;
    }

    public String getCode() {
        return code;
    }

    public String getKind() {
        return kind;
    }
}
