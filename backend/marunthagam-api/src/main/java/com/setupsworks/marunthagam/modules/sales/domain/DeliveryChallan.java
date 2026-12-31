package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

/** The goods of a confirmed order, packed and sent (DOC-01, WHS-05, WHS-20). Not a tax document; no stock moves. */
@Entity
@Table(name = "delivery_challan")
public class DeliveryChallan extends TenantScopedEntity {

    /** The number and where it comes from; never changes. */
    public record Number(UUID fyId, String docNo, LocalDate docDate, UUID idempotencyKey) {
    }

    /** What is packed. Checked by the service against what is left on the order. */
    public record Line(UUID orderLineId, SaleItem item, BigDecimal qty, BigDecimal freeQty) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private SaleBranch branch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private SalesOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private SaleParty customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transporter_id")
    private Transporter transporter;

    /** The invoice that billed it; a cancelled one no longer counts ({@link #getInvoiceId}). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_invoice_id")
    private SalesInvoice invoice;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeliveryChallanStatus status;

    @Column(nullable = false)
    private int parcels;

    @Column(updatable = false)
    private String notes;

    @Column(name = "vehicle_no")
    private String vehicleNo;

    @Column(name = "lr_no")
    private String lrNo;

    @Column(name = "lr_date")
    private LocalDate lrDate;

    @Column(name = "packed_at", nullable = false, updatable = false)
    private Instant packedAt;

    @Column(name = "dispatched_at")
    private Instant dispatchedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "received_by")
    private String receivedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "invoiced_at")
    private Instant invoicedAt;

    @OneToMany(mappedBy = "challan", cascade = CascadeType.ALL)
    @OrderBy("lineNo")
    private List<DeliveryChallanLine> lines = new ArrayList<>();

    /** For lists, so they don't read every line. Not known on a challan made in this transaction. */
    @Formula("(select count(*) from delivery_challan_line l where l.challan_id = id and l.tenant_id = tenant_id)")
    private int lineCount;

    /** Since when it is where it is now. For lists only. */
    @Formula("(case status when 'PACKED' then packed_at when 'DISPATCHED' then dispatched_at else delivered_at end)")
    private Instant since;

    protected DeliveryChallan() {
    }

    public DeliveryChallan(SalesOrder order, SaleBranch branch, Number number, int parcels, String notes, List<Line> lines, UUID by, Instant now) {
        super(order.getTenantId(), by, now);
        this.order = order;
        this.branch = branch;
        this.customer = order.getCustomer();
        this.fyId = number.fyId();
        this.docNo = number.docNo();
        this.docDate = number.docDate();
        this.idempotencyKey = number.idempotencyKey();
        this.status = DeliveryChallanStatus.PACKED;
        this.parcels = parcels;
        this.notes = notes;
        this.packedAt = getCreatedAt();
        for (Line line : lines) {
            this.lines.add(new DeliveryChallanLine(this, this.lines.size() + 1, line, by, now));
        }
    }

    /** {@code transporter}: null for own delivery. */
    public void dispatch(Transporter transporter, String vehicleNo, String lrNo, LocalDate lrDate, UUID by, Instant now) {
        touched(by, now);
        this.status = DeliveryChallanStatus.DISPATCHED;
        this.dispatchedAt = getUpdatedAt();
        this.transporter = transporter;
        this.vehicleNo = vehicleNo;
        this.lrNo = lrNo;
        this.lrDate = lrDate;
    }

    public void changeLr(String lrNo, LocalDate lrDate, UUID by, Instant now) {
        touched(by, now);
        this.lrNo = lrNo;
        this.lrDate = lrDate;
    }

    public void deliver(String receivedBy, UUID by, Instant now) {
        touched(by, now);
        this.status = DeliveryChallanStatus.DELIVERED;
        this.deliveredAt = getUpdatedAt();
        this.receivedBy = receivedBy;
    }

    public void cancel(String reason, UUID by, Instant now) {
        touched(by, now);
        this.status = DeliveryChallanStatus.CANCELLED;
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = reason;
    }

    /** The version moves, so an open page reloads. */
    public void billed(SalesInvoice invoice, UUID by, Instant now) {
        touched(by, now);
        this.invoice = invoice;
        this.invoicedAt = getUpdatedAt();
    }

    /** Its cases were set again. */
    public void packedInto(int parcels, UUID by, Instant now) {
        touched(by, now);
        this.parcels = parcels;
    }

    public UUID getBranchId() {
        return branch.getId();
    }

    public String getBranchName() {
        return branch.getName();
    }

    public UUID getOrderId() {
        return order.getId();
    }

    public String getOrderNo() {
        return order.getDocNo();
    }

    public SaleParty getCustomer() {
        return customer;
    }

    public UUID getCustomerId() {
        return customer.getId();
    }

    public String getCustomerName() {
        return customer.getName();
    }

    public UUID getTransporterId() {
        return transporter == null ? null : transporter.getId();
    }

    public String getTransporterName() {
        return transporter == null ? null : transporter.getName();
    }

    /** Null when no live invoice billed it. */
    public UUID getInvoiceId() {
        return invoice != null && invoice.isLive() ? invoice.getId() : null;
    }

    public String getInvoiceNo() {
        return invoice != null && invoice.isLive() ? invoice.getDocNo() : null;
    }

    public List<DeliveryChallanLine> getLines() {
        return lines;
    }

    public int getLineCount() {
        return lineCount;
    }

    public Instant getSince() {
        return since;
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

    public DeliveryChallanStatus getStatus() {
        return status;
    }

    public int getParcels() {
        return parcels;
    }

    public String getNotes() {
        return notes;
    }

    public String getVehicleNo() {
        return vehicleNo;
    }

    public String getLrNo() {
        return lrNo;
    }

    public LocalDate getLrDate() {
        return lrDate;
    }

    public Instant getPackedAt() {
        return packedAt;
    }

    public Instant getDispatchedAt() {
        return dispatchedAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public String getReceivedBy() {
        return receivedBy;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
