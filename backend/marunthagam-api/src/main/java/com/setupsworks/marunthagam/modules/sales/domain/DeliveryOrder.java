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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/** Goods taken to a customer's home (POS-18). The delivery charge is never part of what the rider collects. */
@Entity
@Table(name = "delivery_order")
public class DeliveryOrder extends TenantScopedEntity {

    /** Checked by the service. {@code zone}: null when no area has the PIN code. */
    public record Content(String billNo, String customerName, String phone, String address, BigDecimal amount,
            boolean cashOnDelivery, String note, String pincode, DeliveryZone zone) {
    }

    /** Given by the database. */
    @Column(insertable = false, updatable = false)
    private Long number;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "bill_no", updatable = false)
    private String billNo;

    @Column(name = "customer_name", nullable = false, updatable = false)
    private String customerName;

    @Column(nullable = false, updatable = false)
    private String phone;

    @Column(nullable = false, updatable = false)
    private String address;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "cash_on_delivery", nullable = false, updatable = false)
    private boolean cashOnDelivery;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeliveryStatus status;

    @Column(name = "rider_id")
    private UUID riderId;

    @Column(updatable = false)
    private String note;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "settlement_id")
    private UUID settlementId;

    @Column(updatable = false)
    private String pincode;

    @Column(name = "zone_id", updatable = false)
    private UUID zoneId;

    @Column(name = "delivery_charge", updatable = false)
    private BigDecimal deliveryCharge;

    /** Every step is kept with its time and rider: a failed trip still counts after someone else delivers the order. */
    @OneToMany(mappedBy = "order", cascade = CascadeType.PERSIST)
    private List<DeliveryOrderEvent> steps = new ArrayList<>();

    protected DeliveryOrder() {
    }

    public DeliveryOrder(UUID tenantId, UUID branchId, Content c, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.billNo = c.billNo();
        this.customerName = c.customerName();
        this.phone = c.phone();
        this.address = c.address();
        this.amount = c.amount();
        this.cashOnDelivery = c.cashOnDelivery();
        this.note = c.note();
        this.pincode = c.pincode();
        this.zoneId = c.zone() == null ? null : c.zone().getId();
        this.deliveryCharge = c.zone() == null ? null : c.zone().chargeFor(c.amount());
        this.status = DeliveryStatus.NEW;
        steps.add(new DeliveryOrderEvent(this, by, now));
    }

    public void move(DeliveryStatus to, UUID rider, UUID by, Instant now) {
        touched(by, now);
        this.status = to;
        this.riderId = rider;
        this.deliveredAt = to == DeliveryStatus.DELIVERED ? now : null;
        steps.add(new DeliveryOrderEvent(this, by, now));
    }

    public long getNumber() {
        return number;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getBillNo() {
        return billNo;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getPhone() {
        return phone;
    }

    public String getAddress() {
        return address;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public boolean isCashOnDelivery() {
        return cashOnDelivery;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public UUID getRiderId() {
        return riderId;
    }

    public String getNote() {
        return note;
    }

    public UUID getSettlementId() {
        return settlementId;
    }

    public UUID getZoneId() {
        return zoneId;
    }

    public BigDecimal getDeliveryCharge() {
        return deliveryCharge;
    }
}
