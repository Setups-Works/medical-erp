package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * An amount asked for at the counter through the business's own provider (POS-08). It is evidence for the cashier, not a
 * posting: the bill's own payment row carries the provider's payment id.
 */
@Entity
@Table(name = "payment_gateway_request")
public class OnlinePaymentRequest extends TenantScopedEntity {

    public enum Kind { LINK, UPI_QR }

    public enum Status { STARTING, WAITING, PAID, CANCELLED, EXPIRED, FAILED }

    /** What the provider made to be paid. */
    public record Link(Kind kind, String id, String url) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "provider_link_id")
    private String linkId;

    @Column
    private String url;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "provider_payment_id")
    private String paymentId;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "invoice_no")
    private String invoiceNo;

    @Column(name = "billed_amount")
    private BigDecimal billed;

    protected OnlinePaymentRequest() {
    }

    public OnlinePaymentRequest(UUID tenantId, UUID branchId, String idempotencyKey, BigDecimal amount, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.idempotencyKey = idempotencyKey;
        this.amount = amount;
        this.kind = Kind.LINK;
        this.status = Status.STARTING;
    }

    public void made(Link link) {
        this.kind = link.kind();
        this.linkId = link.id();
        this.url = link.url();
    }

    /**
     * Moves an unfinished request on. A finished one never changes, except that money which arrived after it was
     * cancelled or ran out is still recorded. False when nothing changed. {@code by} is null when the provider told us.
     */
    public boolean move(Status to, String paymentId, Instant paidAt, UUID by, Instant now) {
        boolean open = status == Status.STARTING || status == Status.WAITING;
        boolean lateMoney = to == Status.PAID && (status == Status.CANCELLED || status == Status.EXPIRED);
        if (to == status || !open && !lateMoney) {
            return false;
        }
        this.status = to;
        this.paymentId = paymentId;
        this.paidAt = paidAt;
        touched(by == null ? getUpdatedBy() : by, now);
        return true;
    }

    /** The bill this money paid, and how much of it that bill used. */
    public void billed(UUID invoiceId, String invoiceNo, BigDecimal used, UUID by, Instant now) {
        this.invoiceId = invoiceId;
        this.invoiceNo = invoiceNo;
        this.billed = used;
        touched(by == null ? getUpdatedBy() : by, now);
    }

    public boolean isPaid() {
        return status == Status.PAID;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Kind getKind() {
        return kind;
    }

    public String getLinkId() {
        return linkId;
    }

    public String getUrl() {
        return url;
    }

    public Status getStatus() {
        return status;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public UUID getInvoiceId() {
        return invoiceId;
    }

    public String getInvoiceNo() {
        return invoiceNo;
    }

    /** Null while it is on no bill. */
    public BigDecimal getBilled() {
        return billed;
    }
}
