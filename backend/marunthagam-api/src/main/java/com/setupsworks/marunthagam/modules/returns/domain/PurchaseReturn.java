package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * Goods going back to a supplier. A draft is a record only; posting it takes the stock out and raises the debit note.
 * A posted return never changes. The list its reason comes from is a fixed column the database fills in.
 */
@Entity
@Table(name = "purchase_return")
public class PurchaseReturn extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private ReturnPlace place;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private ReturnParty party;

    /** The purchase it belongs to, when one is named. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", updatable = false)
    private BoughtBill bill;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(updatable = false)
    private String notes;

    /** The goods come from damaged stock, not from the shelf. */
    @Column(name = "from_damaged", nullable = false, updatable = false)
    private boolean fromDamaged;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PurchaseReturnStatus status = PurchaseReturnStatus.DRAFT;

    @Embedded
    private NoteTotals totals;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @OneToMany(mappedBy = "purchaseReturn", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<PurchaseReturnLine> lines = new ArrayList<>();

    protected PurchaseReturn() {
    }

    /** The number it was given and who it goes to: fixed for its whole life. */
    public record Header(ReturnPlace place, UUID fyId, String docNo, LocalDate docDate, ReturnParty party) {
    }

    /** What was typed, already checked and tidied. */
    public record Content(String reason, String notes, boolean fromDamaged, List<LineContent> lines) {
    }

    public record LineContent(ReturnItem item, ReturnBatch batch, BigDecimal qty, BigDecimal rate, BigDecimal amount) {
    }

    public PurchaseReturn(UUID tenantId, Header header, Content content, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.place = header.place();
        this.fyId = header.fyId();
        this.docNo = header.docNo();
        this.docDate = header.docDate();
        this.party = header.party();
        this.reason = content.reason();
        this.notes = content.notes();
        this.fromDamaged = content.fromDamaged();
        this.idempotencyKey = idempotencyKey;
        this.totals = NoteTotals.untaxed(content.lines().stream().map(LineContent::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        for (LineContent line : content.lines()) {
            lines.add(new PurchaseReturnLine(this, lines.size() + 1, line, by, now));
        }
    }

    public void cancel(String why, UUID by, Instant now) {
        touched(by, now);
        this.status = PurchaseReturnStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = why;
    }

    /** Its lines are taxed first ({@link PurchaseReturnLine#tax}). */
    public void post(NoteTotals taxed, UUID by, Instant now) {
        touched(by, now);
        this.status = PurchaseReturnStatus.POSTED;
        this.postedAt = getUpdatedAt();
        this.totals = taxed;
    }

    public ReturnPlace getPlace() {
        return place;
    }

    public UUID getFyId() {
        return fyId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getParty() {
        return party;
    }

    public BoughtBill getBill() {
        return bill;
    }

    public String getReason() {
        return reason;
    }

    public String getNotes() {
        return notes;
    }

    public boolean isFromDamaged() {
        return fromDamaged;
    }

    public PurchaseReturnStatus getStatus() {
        return status;
    }

    public NoteTotals getTotals() {
        return totals;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public List<PurchaseReturnLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
