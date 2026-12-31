package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.Formula;

/** A bill the counter set aside (POS-09). Its lines are what the counter sent; it never becomes a real bill by itself. */
@Entity
@Table(name = "held_bill")
public class HeldBill extends TenantScopedEntity {

    /** Who it is for and what the counter wrote on it. */
    public record Note(String label, UUID partyId, String customerName, String notes) {
    }

    /** The medicine's name and batch number are the server's own; the numbers are kept as sent. */
    public record Line(UUID itemId, String itemName, UUID batchId, String batchNo, BigDecimal qty, BigDecimal freeQty,
            BigDecimal mrp, BigDecimal rate, BigDecimal discountPct) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private SaleBranch branch;

    @Column(name = "held_by", nullable = false, updatable = false)
    private UUID heldBy;

    @Column(updatable = false)
    private String label;

    @Column(name = "party_id")
    private UUID partyId;

    @Column(name = "customer_name", updatable = false)
    private String customerName;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HeldBillStatus status;

    @Column(name = "held_at", nullable = false, updatable = false)
    private Instant heldAt;

    @Column(name = "discarded_at")
    private Instant discardedAt;

    @Column(name = "discarded_by")
    private UUID discardedBy;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @OneToMany(mappedBy = "bill", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<HeldBillLine> lines = new ArrayList<>();

    /** For lists, so they don't read every line. Not known on a bill made in this transaction. */
    @Formula("(select count(*) from held_bill_line l where l.held_bill_id = id and l.tenant_id = tenant_id)")
    private int lineCount;

    /** For lists only, like {@link #lineCount}. */
    @Formula("(select coalesce(sum(l.qty), 0) from held_bill_line l where l.held_bill_id = id and l.tenant_id = tenant_id)")
    private BigDecimal qtyTotal;

    protected HeldBill() {
    }

    public HeldBill(UUID tenantId, SaleBranch branch, Note note, List<Line> lines, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branch = branch;
        this.heldBy = by;
        this.label = note.label();
        this.partyId = note.partyId();
        this.customerName = note.customerName();
        this.notes = note.notes();
        this.status = HeldBillStatus.HELD;
        this.heldAt = getCreatedAt();
        this.idempotencyKey = idempotencyKey;
        for (Line line : lines) {
            this.lines.add(new HeldBillLine(this, this.lines.size() + 1, line, by, now));
        }
    }

    public void discard(UUID by, Instant now) {
        touched(by, now);
        this.status = HeldBillStatus.DISCARDED;
        this.discardedAt = getUpdatedAt();
        this.discardedBy = by;
    }

    public UUID getBranchId() {
        return branch.getId();
    }

    public String getBranchName() {
        return branch.getName();
    }

    /** Worked out from the lines, so it is right on a new bill too. */
    public BigDecimal totalQty() {
        return lines.stream().map(HeldBillLine::getQty).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public UUID getHeldBy() {
        return heldBy;
    }

    public String getLabel() {
        return label;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getNotes() {
        return notes;
    }

    public HeldBillStatus getStatus() {
        return status;
    }

    public Instant getHeldAt() {
        return heldAt;
    }

    public Instant getDiscardedAt() {
        return discardedAt;
    }

    public UUID getDiscardedBy() {
        return discardedBy;
    }

    public List<HeldBillLine> getLines() {
        return lines;
    }

    public int getLineCount() {
        return lineCount;
    }

    public BigDecimal getQtyTotal() {
        return qtyTotal;
    }
}
