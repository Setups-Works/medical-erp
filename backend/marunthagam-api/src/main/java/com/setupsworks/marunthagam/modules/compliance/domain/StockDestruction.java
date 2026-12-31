package com.setupsworks.marunthagam.modules.compliance.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** Stock that was destroyed (CMP-14), linked to the approved write-off that took it out of the books. Moves no stock. */
@Entity
@Table(name = "stock_destruction")
public class StockDestruction extends TenantScopedEntity implements Persistable<UUID> {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "destroyed_on", nullable = false, updatable = false)
    private LocalDate destroyedOn;

    @Column(name = "adjustment_id", nullable = false, updatable = false)
    private UUID adjustmentId;

    @Column(name = "adjustment_no", nullable = false, updatable = false)
    private String adjustmentNo;

    @Column(name = "reason_code", nullable = false, updatable = false)
    private String reasonCode;

    @Column(name = "method_code", nullable = false, updatable = false)
    private String methodCode;

    @Column(nullable = false, updatable = false)
    private String location;

    @Column(updatable = false)
    private String agency;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DestructionStatus status = DestructionStatus.POSTED;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @OneToMany(mappedBy = "destruction", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<StockDestructionLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "destruction", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<StockDestructionWitness> witnesses = new ArrayList<>();

    @Transient
    private boolean fresh;

    protected StockDestruction() {
    }

    /** What was typed, already checked and tidied. */
    public record Particulars(LocalDate destroyedOn, String reasonCode, String methodCode, String location,
            String agency, String notes) {
    }

    /** The write-off it belongs to. */
    public record Source(UUID adjustmentId, String adjustmentNo, UUID branchId) {
    }

    public StockDestruction(UUID tenantId, Source source, UUID fyId, String docNo, Particulars p, String idempotencyKey,
            UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = source.branchId();
        this.fyId = fyId;
        this.docNo = docNo;
        this.destroyedOn = p.destroyedOn();
        this.adjustmentId = source.adjustmentId();
        this.adjustmentNo = source.adjustmentNo();
        this.reasonCode = p.reasonCode();
        this.methodCode = p.methodCode();
        this.location = p.location();
        this.agency = p.agency();
        this.notes = p.notes();
        this.idempotencyKey = idempotencyKey;
        this.fresh = true;
    }

    public void addLine(UUID adjustmentLineId, UUID batchId, UUID itemId, String itemName, String batchNo,
            LocalDate expiry, BigDecimal qty) {
        lines.add(new StockDestructionLine(this, lines.size() + 1, adjustmentLineId, batchId, itemId, itemName, batchNo,
                expiry, qty));
    }

    public void addWitness(String name, String designation) {
        witnesses.add(new StockDestructionWitness(this, witnesses.size() + 1, name, designation));
    }

    public void cancel(String reason, UUID by, Instant now) {
        this.status = DestructionStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now.truncatedTo(ChronoUnit.MICROS); // what PostgreSQL keeps
        touched(by, now);
    }

    /** The key is always set, so Spring Data would otherwise merge a new record and look for its lines. */
    @Override
    public boolean isNew() {
        return fresh;
    }

    public BigDecimal totalQty() {
        return lines.stream().map(StockDestructionLine::getQty).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDestroyedOn() {
        return destroyedOn;
    }

    public UUID getAdjustmentId() {
        return adjustmentId;
    }

    public String getAdjustmentNo() {
        return adjustmentNo;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getMethodCode() {
        return methodCode;
    }

    public String getLocation() {
        return location;
    }

    public String getAgency() {
        return agency;
    }

    public String getNotes() {
        return notes;
    }

    public DestructionStatus getStatus() {
        return status;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public List<StockDestructionLine> getLines() {
        return lines;
    }

    public List<StockDestructionWitness> getWitnesses() {
        return witnesses;
    }
}
