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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;

/** A sale a sub-stockist reports. It moves no stock or money of ours; it is cancelled, never changed. */
@Entity
@Table(name = "sub_stockist_sale")
public class SubStockistSale extends TenantScopedEntity {

    public enum Status {
        POSTED, CANCELLED
    }

    /** Checked by the service. */
    public record Content(LocalDate docDate, String soldTo, String reference, String notes, List<Line> lines) {
    }

    public record Line(SaleItem item, String batchNo, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal amount) {
    }

    @Column(name = "sub_stockist_id", nullable = false, updatable = false)
    private UUID subStockistId;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "sold_to", nullable = false, updatable = false)
    private String soldTo;

    @Column(updatable = false)
    private String reference;

    @Column(updatable = false)
    private String notes;

    @Column(nullable = false, updatable = false)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    @OneToMany(mappedBy = "sale", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<SubStockistSaleLine> lines = new ArrayList<>();

    protected SubStockistSale() {
    }

    public SubStockistSale(UUID tenantId, UUID subStockistId, Content content, UUID key, UUID by, Instant now) {
        super(tenantId, by, now);
        this.subStockistId = subStockistId;
        this.docDate = content.docDate();
        this.soldTo = content.soldTo();
        this.reference = content.reference();
        this.notes = content.notes();
        this.total = content.lines().stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        this.status = Status.POSTED;
        this.idempotencyKey = key;
        for (Line l : content.lines()) {
            lines.add(new SubStockistSaleLine(this, lines.size() + 1, l));
        }
    }

    public void cancel(String reason, UUID by, Instant now) {
        touched(by, now);
        this.status = Status.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now;
    }

    public List<SubStockistSaleLine> getLines() {
        return lines;
    }

    public UUID getSubStockistId() {
        return subStockistId;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public String getSoldTo() {
        return soldTo;
    }

    public String getReference() {
        return reference;
    }

    public String getNotes() {
        return notes;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public Status getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
