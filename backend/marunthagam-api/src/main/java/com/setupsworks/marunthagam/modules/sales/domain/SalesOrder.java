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

/** What a customer or retailer asks for before the bill (WHS-01). Not a tax document; only a draft can be changed. */
@Entity
@Table(name = "sales_order")
public class SalesOrder extends TenantScopedEntity {

    /** The number and where it comes from; never changes. */
    public record Number(SaleBranch branch, UUID fyId, String docNo, LocalDate docDate, UUID idempotencyKey) {
    }

    /** What can change on a draft. Checked by the service. */
    public record Content(SaleParty customer, String source, LocalDate expectedDate, String notes, List<Line> lines) {
    }

    /** The amount is already worked out by the rules. */
    public record Line(SaleItem item, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal discountPct,
            BigDecimal amount) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private SaleBranch branch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private SaleParty customer;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(nullable = false)
    private String source;

    @Column(name = "expected_date")
    private LocalDate expectedDate;

    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SalesOrderStatus status;

    @Column(nullable = false)
    private BigDecimal subtotal;

    @Column(name = "credit_exposure")
    private BigDecimal creditExposure;

    @Column(name = "credit_override_used", nullable = false)
    private boolean creditOverrideUsed;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo")
    private List<SalesOrderLine> lines = new ArrayList<>();

    /** For lists, so they don't read every line. Not known on an order made in this transaction. */
    @Formula("(select count(*) from sales_order_line l where l.order_id = id and l.tenant_id = tenant_id)")
    private int lineCount;

    protected SalesOrder() {
    }

    public SalesOrder(UUID tenantId, Number number, Content content, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branch = number.branch();
        this.fyId = number.fyId();
        this.docNo = number.docNo();
        this.docDate = number.docDate();
        this.idempotencyKey = number.idempotencyKey();
        this.status = SalesOrderStatus.DRAFT;
        fill(content, by, now);
    }

    /** The new lines may reuse numbers and medicines: {@link #removeLines} and a flush come first. */
    public void change(Content content, UUID by, Instant now) {
        touched(by, now);
        fill(content, by, now);
    }

    public void removeLines() {
        lines.clear();
    }

    private void fill(Content c, UUID by, Instant now) {
        this.customer = c.customer();
        this.source = c.source();
        this.expectedDate = c.expectedDate();
        this.notes = c.notes();
        this.subtotal = SalesOrderRules.subtotal(c.lines().stream().map(Line::amount).toList());
        for (Line line : c.lines()) {
            lines.add(new SalesOrderLine(this, lines.size() + 1, line, by, now));
        }
    }

    /** Keeps the credit check's answer: what it was checked at, and whether an override covered it. */
    public void confirm(BigDecimal exposure, boolean overrideUsed, UUID by, Instant now) {
        touched(by, now);
        this.status = SalesOrderStatus.CONFIRMED;
        this.confirmedAt = now;
        this.creditExposure = exposure;
        this.creditOverrideUsed = overrideUsed;
    }

    public void cancel(String reason, UUID by, Instant now) {
        touched(by, now);
        this.status = SalesOrderStatus.CANCELLED;
        this.cancelledAt = now;
        this.cancelReason = reason;
    }

    public UUID getBranchId() {
        return branch.getId();
    }

    public String getBranchName() {
        return branch.getName();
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

    public List<SalesOrderLine> getLines() {
        return lines;
    }

    public int getLineCount() {
        return lineCount;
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

    public String getSource() {
        return source;
    }

    public LocalDate getExpectedDate() {
        return expectedDate;
    }

    public String getNotes() {
        return notes;
    }

    public SalesOrderStatus getStatus() {
        return status;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getCreditExposure() {
        return creditExposure;
    }

    public boolean isCreditOverrideUsed() {
        return creditOverrideUsed;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
