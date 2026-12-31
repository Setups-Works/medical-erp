package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** What a collector says they got for one bill. It is a report: it never changes the invoice or the ledger. */
@Entity
@Table(name = "collection_entry")
public class CollectionEntry extends TenantScopedEntity {

    /** Reference and note may be null. */
    public record Noted(BigDecimal amount, LocalDate collectedOn, String reference, String note) {
    }

    @Column(name = "sheet_id", nullable = false, updatable = false)
    private UUID sheetId;

    @Column(name = "line_id", nullable = false, updatable = false)
    private UUID lineId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "collected_on", nullable = false, updatable = false)
    private LocalDate collectedOn;

    @Column(updatable = false)
    private String reference;

    @Column(updatable = false)
    private String note;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    protected CollectionEntry() {
    }

    public CollectionEntry(CollectionSheetLine line, Noted noted, UUID by, Instant now) {
        super(line.getTenantId(), by, now);
        this.sheetId = line.getSheetId();
        this.lineId = line.getId();
        this.amount = noted.amount();
        this.collectedOn = noted.collectedOn();
        this.reference = noted.reference();
        this.note = noted.note();
        this.recordedBy = by;
    }

    public UUID getLineId() {
        return lineId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getCollectedOn() {
        return collectedOn;
    }

    public String getReference() {
        return reference;
    }

    public String getNote() {
        return note;
    }

    public UUID getRecordedBy() {
        return recordedBy;
    }
}
