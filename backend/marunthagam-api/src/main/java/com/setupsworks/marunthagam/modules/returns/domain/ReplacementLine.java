package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** What is promised for one line of a sales return, and how much of it has gone out. */
@Entity
@Table(name = "replacement_line")
public class ReplacementLine extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "replacement_id", nullable = false, updatable = false)
    private Replacement replacement;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "return_line_id", nullable = false, updatable = false)
    private UUID returnLineId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(name = "qty_due", nullable = false, updatable = false)
    private BigDecimal qtyDue;

    @Column(name = "qty_replaced", nullable = false)
    private BigDecimal qtyReplaced = BigDecimal.ZERO;

    protected ReplacementLine() {
    }

    ReplacementLine(Replacement replacement, int lineNo, Replacement.LineContent content, UUID by, Instant now) {
        super(replacement.getTenantId(), by, now);
        this.replacement = replacement;
        this.lineNo = lineNo;
        this.returnLineId = content.returnLineId();
        this.itemId = content.itemId();
        this.itemName = content.itemName();
        this.qtyDue = content.qty();
    }

    /** The caller has checked that no more goes out than is still due. */
    public void supply(BigDecimal qty, UUID by, Instant now) {
        touched(by, now);
        this.qtyReplaced = qtyReplaced.add(qty);
    }

    public BigDecimal getRemaining() {
        return qtyDue.subtract(qtyReplaced);
    }

    public Replacement getReplacement() {
        return replacement;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getReturnLineId() {
        return returnLineId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public String getItemName() {
        return itemName;
    }

    public BigDecimal getQtyDue() {
        return qtyDue;
    }

    public BigDecimal getQtyReplaced() {
        return qtyReplaced;
    }
}
