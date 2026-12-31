package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** The data of an e-way bill for a posted invoice, and what the portal answered (WHS-07). One live bill per invoice. */
@Entity
@Table(name = "eway_bill")
public class EwayBill extends TenantScopedEntity {

    /** The invoice as it was when the bill was prepared. */
    public record Invoice(UUID branchId, UUID invoiceId, String docNo, LocalDate docDate, String customerName, BigDecimal value) {
    }

    /** How the goods travel. Checked by the service. */
    public record Transport(String mode, String vehicleType, String vehicleNo, String transporterGstin, String transporterName,
            String docNo, LocalDate docDate, int distanceKm) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EwayBillStatus status;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "customer_name", updatable = false)
    private String customerName;

    @Column(name = "consignment_value", nullable = false, updatable = false)
    private BigDecimal value;

    @Column(name = "transport_mode", nullable = false)
    private String transportMode;

    @Column(name = "vehicle_type")
    private String vehicleType;

    @Column(name = "vehicle_no")
    private String vehicleNo;

    @Column(name = "transporter_gstin")
    private String transporterGstin;

    @Column(name = "transporter_name")
    private String transporterName;

    @Column(name = "trans_doc_no")
    private String transDocNo;

    @Column(name = "trans_doc_date")
    private LocalDate transDocDate;

    @Column(name = "distance_km", nullable = false)
    private int distanceKm;

    @Column(name = "ewb_no")
    private String ewbNo;

    @Column(name = "ewb_generated_on")
    private LocalDate generatedOn;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    protected EwayBill() {
    }

    public EwayBill(UUID tenantId, Invoice invoice, Transport transport, UUID by, Instant now) {
        super(tenantId, by, now);
        this.status = EwayBillStatus.PREPARED;
        this.branchId = invoice.branchId();
        this.invoiceId = invoice.invoiceId();
        this.docNo = invoice.docNo();
        this.docDate = invoice.docDate();
        this.customerName = invoice.customerName();
        this.value = invoice.value();
        carry(transport);
    }

    public void change(Transport transport, UUID by, Instant now) {
        touched(by, now);
        carry(transport);
    }

    private void carry(Transport t) {
        this.transportMode = t.mode();
        this.vehicleType = t.vehicleType();
        this.vehicleNo = t.vehicleNo();
        this.transporterGstin = t.transporterGstin();
        this.transporterName = t.transporterName();
        this.transDocNo = t.docNo();
        this.transDocDate = t.docDate();
        this.distanceKm = t.distanceKm();
    }

    /** The number the portal gave. */
    public void generated(String ewbNo, LocalDate on, LocalDate validUntil, UUID by, Instant now) {
        touched(by, now);
        this.status = EwayBillStatus.GENERATED;
        this.ewbNo = ewbNo;
        this.generatedOn = on;
        this.validUntil = validUntil;
    }

    public void cancel(String reason, UUID by, Instant now) {
        touched(by, now);
        this.status = EwayBillStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = reason;
    }

    public boolean isOverDimensional() {
        return "ODC".equals(vehicleType);
    }

    /** Days it stays valid, as the rules say; the portal decides. */
    public int getValidityDays() {
        return EwayRules.validityDays(distanceKm, isOverDimensional());
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getInvoiceId() {
        return invoiceId;
    }

    public EwayBillStatus getStatus() {
        return status;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public String getCustomerName() {
        return customerName;
    }

    public BigDecimal getValue() {
        return value;
    }

    public String getTransportMode() {
        return transportMode;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public String getVehicleNo() {
        return vehicleNo;
    }

    public String getTransporterGstin() {
        return transporterGstin;
    }

    public String getTransporterName() {
        return transporterName;
    }

    public String getTransDocNo() {
        return transDocNo;
    }

    public LocalDate getTransDocDate() {
        return transDocDate;
    }

    public int getDistanceKm() {
        return distanceKm;
    }

    public String getEwbNo() {
        return ewbNo;
    }

    public LocalDate getGeneratedOn() {
        return generatedOn;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
