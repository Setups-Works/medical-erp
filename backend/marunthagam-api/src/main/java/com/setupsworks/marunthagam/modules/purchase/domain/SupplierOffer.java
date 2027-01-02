package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.Table;

/** One line of a distributor's price list. Without {@code itemId}, nobody has said yet which of our medicines it is. */
@Entity
@Table(name = "supplier_offer")
public class SupplierOffer extends TenantScopedEntity {

    public enum MatchedBy {
        CODE, NAME, PERSON
    }

    /** The line as the file had it, already checked. A null {@code stockQty}: the list doesn't say. */
    public record Content(String code, String name, String packLabel, String manufacturer, BigDecimal rate,
            BigDecimal discountPct, BigDecimal schemeBuy, BigDecimal schemeFree, BigDecimal stockQty) {
    }

    @Column(name = "list_id", nullable = false, updatable = false)
    private UUID listId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "supplier_code", updatable = false)
    private String code;

    @Column(nullable = false, updatable = false)
    private String name;

    @Column(name = "pack_label", updatable = false)
    private String packLabel;

    @Column(updatable = false)
    private String manufacturer;

    @Column(name = "item_id")
    private UUID itemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "matched_by")
    private MatchedBy matchedBy;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(name = "discount_pct", nullable = false, updatable = false)
    private BigDecimal discountPct;

    @Column(name = "scheme_buy", updatable = false)
    private BigDecimal schemeBuy;

    @Column(name = "scheme_free", updatable = false)
    private BigDecimal schemeFree;

    @Column(name = "stock_qty", updatable = false)
    private BigDecimal stockQty;

    protected SupplierOffer() {
    }

    public SupplierOffer(UUID tenantId, UUID listId, int lineNo, Content content, UUID by, Instant now) {
        super(tenantId, by, now);
        this.listId = listId;
        this.lineNo = lineNo;
        this.code = content.code();
        this.name = content.name();
        this.packLabel = content.packLabel();
        this.manufacturer = content.manufacturer();
        this.rate = content.rate();
        this.discountPct = content.discountPct();
        this.schemeBuy = content.schemeBuy();
        this.schemeFree = content.schemeFree();
        this.stockQty = content.stockQty();
    }

    /** Known from before: by the supplier's code, or by a person's earlier answer. */
    public void known(UUID item, MatchedBy how) {
        this.itemId = item;
        this.matchedBy = how;
    }

    public void answered(UUID item, UUID by, Instant now) {
        known(item, MatchedBy.PERSON);
        touched(by, now);
    }
}
