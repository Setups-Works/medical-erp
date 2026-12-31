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

/** A debit note on a supplier. A posted note never changes; a rate note may still be cancelled. */
@Entity
@Table(name = "purchase_debit_note")
public class PurchaseDebitNote extends TenantScopedEntity implements RateNote {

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

    /** The return it was raised for; null for a rate note. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "return_id", updatable = false)
    private PurchaseReturn purchaseReturn;

    /** The purchase a rate note is raised against; null for the note of a return. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_invoice_id", updatable = false)
    private BoughtBill bill;

    @Column(name = "rate_difference", nullable = false, updatable = false)
    private boolean rateDifference;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DebitNoteStatus status = DebitNoteStatus.POSTED;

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

    protected PurchaseDebitNote() {
    }

    /** The posted note of a posted return. */
    public PurchaseDebitNote(PurchaseReturn goods, NoteNumber number, NoteTotals totals, UUID idempotencyKey, UUID by,
            Instant now) {
        super(goods.getTenantId(), by, now);
        this.place = goods.getPlace();
        this.fyId = number.fyId();
        this.docNo = number.docNo();
        this.docDate = number.docDate();
        this.party = goods.getParty();
        this.purchaseReturn = goods;
        this.totals = totals;
        this.idempotencyKey = idempotencyKey;
        this.postedAt = getCreatedAt();
    }

    /** The posted debit note of a price difference on a posted purchase. */
    public static PurchaseDebitNote ofRateDifference(UUID tenantId, ReturnPlace place, NoteNumber number,
            BoughtBill bill, String notes, NoteTotals totals, UUID idempotencyKey, UUID by, Instant now) {
        PurchaseDebitNote note = new PurchaseDebitNote(tenantId, by, now);
        note.place = place;
        note.fyId = number.fyId();
        note.docNo = number.docNo();
        note.docDate = number.docDate();
        note.party = bill.getParty();
        note.bill = bill;
        note.notes = notes;
        note.totals = totals;
        note.rateDifference = true;
        note.idempotencyKey = idempotencyKey;
        note.postedAt = note.getCreatedAt();
        return note;
    }

    private PurchaseDebitNote(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    public void cancel(String why, UUID by, Instant now) {
        touched(by, now);
        this.status = DebitNoteStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = why;
    }

    public BoughtBill getBill() {
        return bill;
    }

    public boolean isRateDifference() {
        return rateDifference;
    }

    @Override
    public ReturnPlace getPlace() {
        return place;
    }

    public UUID getFyId() {
        return fyId;
    }

    @Override
    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getParty() {
        return party;
    }

    public PurchaseReturn getPurchaseReturn() {
        return purchaseReturn;
    }

    public String getNotes() {
        return notes;
    }

    @Override
    public DebitNoteStatus getStatus() {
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
}
