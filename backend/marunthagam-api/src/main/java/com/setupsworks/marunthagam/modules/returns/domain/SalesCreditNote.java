package com.setupsworks.marunthagam.modules.returns.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A credit note to a customer: raised when a sales return is posted, or for a price difference (a rate note). A posted
 * note never changes; a rate note may still be cancelled. The list its settlement comes from is a fixed column the
 * database fills in.
 */
@Entity
@Table(name = "sales_credit_note")
public class SalesCreditNote extends TenantScopedEntity implements RateNote {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private ReturnPlace place;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "credit_note_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "note_date", nullable = false, updatable = false)
    private LocalDate docDate;

    /** Null for a counter sale without a customer account. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id", updatable = false)
    private ReturnParty party;

    @Column(name = "customer_name", updatable = false)
    private String customerName;

    @Column(name = "customer_gstin", updatable = false)
    private String customerGstin;

    /** The return it was raised for; null for a rate note. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_return_id", updatable = false)
    private SalesReturn salesReturn;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_invoice_id", updatable = false)
    private SoldBill bill;

    @Column(name = "settle_mode", updatable = false)
    private String settleMode;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SalesCreditNoteStatus status = SalesCreditNoteStatus.POSTED;

    @Embedded
    private NoteTotals totals;

    @Column(name = "rate_difference", nullable = false, updatable = false)
    private boolean rateDifference;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected SalesCreditNote() {
    }

    /** The posted credit note of a price difference on a posted invoice. */
    public static SalesCreditNote ofRateDifference(UUID tenantId, ReturnPlace place, NoteNumber number, SoldBill bill,
            String settleMode, String notes, NoteTotals totals, UUID idempotencyKey, UUID by, Instant now) {
        SalesCreditNote note = new SalesCreditNote(tenantId, by, now);
        note.place = place;
        note.fyId = number.fyId();
        note.docNo = number.docNo();
        note.docDate = number.docDate();
        note.party = bill.getParty();
        note.customerName = bill.getPartyName();
        note.customerGstin = bill.getCustomerGstin();
        note.bill = bill;
        note.settleMode = settleMode;
        note.notes = notes;
        note.totals = totals;
        note.rateDifference = true;
        note.idempotencyKey = idempotencyKey;
        note.postedAt = note.getCreatedAt();
        return note;
    }

    /** The posted credit note of a sales return. {@code totals} may differ in paise: an exchange is rounded. */
    public static SalesCreditNote ofReturn(SalesReturn goods, NoteNumber number, String settleMode, NoteTotals totals,
            UUID idempotencyKey, UUID by, Instant now) {
        SalesCreditNote note = new SalesCreditNote(goods.getTenantId(), by, now);
        note.place = goods.getPlace();
        note.fyId = number.fyId();
        note.docNo = number.docNo();
        note.docDate = number.docDate();
        note.party = goods.getParty();
        note.customerName = goods.getPartyName();
        note.customerGstin = goods.getBill() == null ? null : goods.getBill().getCustomerGstin();
        note.salesReturn = goods;
        note.bill = goods.getBill();
        note.settleMode = settleMode;
        note.totals = totals;
        note.idempotencyKey = idempotencyKey;
        note.postedAt = note.getCreatedAt();
        return note;
    }

    private SalesCreditNote(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    public void cancel(String why, UUID by, Instant now) {
        touched(by, now);
        this.status = SalesCreditNoteStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = why;
    }

    /** The name on the note, or else the customer's name. */
    public String getPartyName() {
        return customerName != null || party == null ? customerName : party.getName();
    }

    @Override
    public ReturnPlace getPlace() {
        return place;
    }

    @Override
    public String getDocNo() {
        return docNo;
    }

    @Override
    public SalesCreditNoteStatus getStatus() {
        return status;
    }

    public UUID getFyId() {
        return fyId;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getParty() {
        return party;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerGstin() {
        return customerGstin;
    }

    public SalesReturn getSalesReturn() {
        return salesReturn;
    }

    public SoldBill getBill() {
        return bill;
    }

    public String getSettleMode() {
        return settleMode;
    }

    public String getNotes() {
        return notes;
    }

    public NoteTotals getTotals() {
        return totals;
    }

    public boolean isRateDifference() {
        return rateDifference;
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
}
