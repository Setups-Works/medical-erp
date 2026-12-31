package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** The price difference at one GST rate of a rate note. Written once with its note, never changed. */
@Entity
@Table(name = "rate_note_line")
public class RateNoteLine implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    /** One of the two notes is always set, never both. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credit_note_id", updatable = false)
    private SalesCreditNote creditNote;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "debit_note_id", updatable = false)
    private PurchaseDebitNote debitNote;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "gst_rate", nullable = false, updatable = false)
    private BigDecimal gstRate;

    @Column(nullable = false, updatable = false)
    private BigDecimal taxable;

    @Column(nullable = false, updatable = false)
    private BigDecimal cgst;

    @Column(nullable = false, updatable = false)
    private BigDecimal sgst;

    @Column(nullable = false, updatable = false)
    private BigDecimal igst;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Transient
    private boolean added;

    protected RateNoteLine() {
    }

    /** The GST worked out for the difference at one rate. */
    public record Tax(BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    public static RateNoteLine of(SalesCreditNote note, int lineNo, Tax tax) {
        RateNoteLine line = new RateNoteLine(note, lineNo, tax);
        line.creditNote = note;
        return line;
    }

    public static RateNoteLine of(PurchaseDebitNote note, int lineNo, Tax tax) {
        RateNoteLine line = new RateNoteLine(note, lineNo, tax);
        line.debitNote = note;
        return line;
    }

    private RateNoteLine(TenantScopedEntity note, int lineNo, Tax tax) {
        this.id = Uuids.v7();
        this.tenantId = note.getTenantId();
        this.lineNo = lineNo;
        this.gstRate = tax.gstRate();
        this.taxable = tax.taxable();
        this.cgst = tax.cgst();
        this.sgst = tax.sgst();
        this.igst = tax.igst();
        this.createdAt = note.getCreatedAt();
        this.createdBy = note.getCreatedBy();
        this.added = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** Only a line made here is new; one read from the database never is. */
    @Override
    public boolean isNew() {
        return added;
    }

    public BigDecimal getTotal() {
        return taxable.add(cgst).add(sgst).add(igst);
    }

    public int getLineNo() {
        return lineNo;
    }

    public BigDecimal getGstRate() {
        return gstRate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getCgst() {
        return cgst;
    }

    public BigDecimal getSgst() {
        return sgst;
    }

    public BigDecimal getIgst() {
        return igst;
    }
}
