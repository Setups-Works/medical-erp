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

/** A customer waiting for a medicine that was out of stock (CRM-11). The screen makes the id, so a retry is found again. */
@Entity
@Table(name = "stock_request")
public class StockRequest extends TenantScopedEntity {

    /** What the customer asked for, already checked. */
    public record Content(UUID branchId, UUID customerId, PurchaseItem item, BigDecimal qty, String note) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    /** As it was called on that day. */
    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(updatable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StockRequestStatus status = StockRequestStatus.OPEN;

    @Column(name = "short_book_fed", nullable = false, updatable = false)
    private boolean shortBookFed;

    @Column(name = "notified_at")
    private Instant notifiedAt;

    @Column(name = "notify_channel")
    private String notifyChannel;

    @Column(name = "notify_status")
    private String notifyStatus;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "close_reason")
    private String closeReason;

    protected StockRequest() {
    }

    public StockRequest(UUID id, UUID tenantId, Content content, boolean shortBookFed, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.branchId = content.branchId();
        this.customerId = content.customerId();
        this.itemId = content.item().getId();
        this.itemName = content.item().getName();
        this.qty = content.qty();
        this.note = content.note();
        this.shortBookFed = shortBookFed;
    }

    /** The stock arrived. How the customer was told is recorded after the message went. */
    public void arrived(Instant now) {
        this.status = StockRequestStatus.NOTIFIED;
        this.notifyChannel = "NONE";
        this.notifyStatus = "NOT_SENT";
        touched(getUpdatedBy(), now);
        this.notifiedAt = getUpdatedAt();
    }

    public void collected(UUID by, Instant now) {
        close(StockRequestStatus.FULFILLED, null, by, now);
    }

    public void cancel(String reason, UUID by, Instant now) {
        close(StockRequestStatus.CANCELLED, reason, by, now);
    }

    private void close(StockRequestStatus outcome, String reason, UUID by, Instant now) {
        this.status = outcome;
        this.closeReason = reason;
        touched(by, now);
        this.closedAt = getUpdatedAt();
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getItemName() {
        return itemName;
    }

    public StockRequestStatus getStatus() {
        return status;
    }
}
