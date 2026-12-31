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

/** Money sent back to a customer through the business's own provider (POS-08). */
@Entity
@Table(name = "payment_gateway_refund")
public class OnlinePaymentRefund extends TenantScopedEntity {

    /** STARTING: sent, no answer seen yet (the money may be on its way). PENDING: the provider took it. */
    public enum Status {
        STARTING, PENDING, PROCESSED, FAILED;

        public boolean isFinal() {
            return this == PROCESSED || this == FAILED;
        }
    }

    /** What was asked; without a credit note its id and number are null. */
    public record Ask(UUID creditNoteId, String creditNoteNo, BigDecimal amount, String reason) {
    }

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Column(name = "credit_note_id", updatable = false)
    private UUID creditNoteId;

    @Column(name = "credit_note_no", updatable = false)
    private String creditNoteNo;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "provider_refund_id")
    private String providerRefundId;

    @Column
    private String failure;

    protected OnlinePaymentRefund() {
    }

    public OnlinePaymentRefund(OnlinePaymentRequest request, Ask ask, String idempotencyKey, UUID by, Instant now) {
        super(request.getTenantId(), by, now);
        this.requestId = request.getId();
        this.creditNoteId = ask.creditNoteId();
        this.creditNoteNo = ask.creditNoteNo();
        this.amount = ask.amount();
        this.reason = ask.reason();
        this.idempotencyKey = idempotencyKey;
        this.status = Status.STARTING;
    }

    /** False when it already is there, or is final: an older answer never takes a refund back a step. */
    public boolean move(Status to, String providerRefundId, String failure, UUID by, Instant now) {
        if (status == to || status.isFinal()) {
            return false;
        }
        this.status = to;
        if (providerRefundId != null) {
            this.providerRefundId = providerRefundId;
        }
        this.failure = failure;
        touched(by == null ? getUpdatedBy() : by, now);
        return true;
    }

    /** It counts as sent back: only a refund that failed does not. */
    public boolean isLive() {
        return status != Status.FAILED;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public UUID getCreditNoteId() {
        return creditNoteId;
    }

    public String getCreditNoteNo() {
        return creditNoteNo;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getReason() {
        return reason;
    }

    public Status getStatus() {
        return status;
    }

    public String getProviderRefundId() {
        return providerRefundId;
    }

    public String getFailure() {
        return failure;
    }
}
