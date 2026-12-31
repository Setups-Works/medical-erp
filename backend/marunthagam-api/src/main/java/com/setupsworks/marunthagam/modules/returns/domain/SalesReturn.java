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
 * Goods a customer brings back. A draft is a record only; posting it brings saleable stock back and raises the credit
 * note, and a posted return never changes. The list its reason comes from is a fixed column the database fills in.
 */
@Entity
@Table(name = "sales_return")
public class SalesReturn extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private ReturnPlace place;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "return_no", nullable = false, updatable = false)
    private String returnNo;

    @Column(name = "return_date", nullable = false, updatable = false)
    private LocalDate returnDate;

    /** Null when the goods came back without the bill. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_invoice_id", updatable = false)
    private SoldBill bill;

    /** Null for a counter sale without a customer account. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id", updatable = false)
    private ReturnParty party;

    @Column(name = "customer_name", updatable = false)
    private String customerName;

    @Column(name = "reason_code", nullable = false)
    private String reasonCode;

    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SalesReturnStatus status = SalesReturnStatus.DRAFT;

    @Embedded
    private NoteTotals totals;

    @Column(name = "no_bill", nullable = false, updatable = false)
    private boolean noBill;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected SalesReturn() {
    }

    /** The number it was given and where the goods come from: fixed for its whole life. No bill: goods without one. */
    public record Header(ReturnPlace place, UUID fyId, String returnNo, LocalDate returnDate, SoldBill bill,
            ReturnParty party, String customerName) {
    }

    public SalesReturn(UUID tenantId, Header header, String reasonCode, String notes, NoteTotals totals,
            UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.place = header.place();
        this.fyId = header.fyId();
        this.returnNo = header.returnNo();
        this.returnDate = header.returnDate();
        this.bill = header.bill();
        this.party = header.party();
        this.customerName = header.customerName();
        this.noBill = header.bill() == null;
        this.reasonCode = reasonCode;
        this.notes = notes;
        this.totals = totals;
        this.idempotencyKey = idempotencyKey;
    }

    /** New content of a draft; its lines are changed beside it. */
    public void change(String reason, String text, NoteTotals sums, UUID by, Instant now) {
        touched(by, now);
        this.reasonCode = reason;
        this.notes = text;
        this.totals = sums;
    }

    public void cancel(String why, UUID by, Instant now) {
        touched(by, now);
        this.status = SalesReturnStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = why;
    }

    /** {@code sums}: with the cess and the round-off that posting works out. */
    public void post(NoteTotals sums, UUID by, Instant now) {
        touched(by, now);
        this.status = SalesReturnStatus.POSTED;
        this.postedAt = getUpdatedAt();
        this.totals = sums;
    }

    /** The name on the document, or else the customer's name. */
    public String getPartyName() {
        return customerName != null || party == null ? customerName : party.getName();
    }

    public ReturnPlace getPlace() {
        return place;
    }

    public UUID getFyId() {
        return fyId;
    }

    public String getReturnNo() {
        return returnNo;
    }

    public LocalDate getReturnDate() {
        return returnDate;
    }

    public SoldBill getBill() {
        return bill;
    }

    public ReturnParty getParty() {
        return party;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getNotes() {
        return notes;
    }

    public SalesReturnStatus getStatus() {
        return status;
    }

    public NoteTotals getTotals() {
        return totals;
    }

    public boolean isNoBill() {
        return noBill;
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
