package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One bill on a collection sheet, with what was open on it when it was tagged. */
@Entity
@Table(name = "collection_sheet_line")
public class CollectionSheetLine extends TenantScopedEntity {

    /** The bill as the books have it. */
    public record Bill(UUID customerId, UUID invoiceId, String invoiceNo, LocalDate invoiceDate, LocalDate dueDate,
            BigDecimal open) {
    }

    @Column(name = "sheet_id", nullable = false, updatable = false)
    private UUID sheetId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "invoice_no", nullable = false, updatable = false)
    private String invoiceNo;

    @Column(name = "invoice_date", nullable = false, updatable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date", updatable = false)
    private LocalDate dueDate;

    @Column(name = "assigned_amount", nullable = false, updatable = false)
    private BigDecimal assigned;

    /** True while the sheet is open: the bill can then be on no other open sheet. */
    @Column(nullable = false)
    private boolean active;

    protected CollectionSheetLine() {
    }

    public CollectionSheetLine(CollectionSheet sheet, int lineNo, Bill bill, UUID by, Instant now) {
        super(sheet.getTenantId(), by, now);
        this.sheetId = sheet.getId();
        this.lineNo = lineNo;
        this.customerId = bill.customerId();
        this.invoiceId = bill.invoiceId();
        this.invoiceNo = bill.invoiceNo();
        this.invoiceDate = bill.invoiceDate();
        this.dueDate = bill.dueDate();
        this.assigned = bill.open();
        this.active = true;
    }

    public UUID getSheetId() {
        return sheetId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getInvoiceId() {
        return invoiceId;
    }

    public String getInvoiceNo() {
        return invoiceNo;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public BigDecimal getAssigned() {
        return assigned;
    }
}
