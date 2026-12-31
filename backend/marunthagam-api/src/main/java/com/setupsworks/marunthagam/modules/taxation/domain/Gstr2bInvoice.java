package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** A supplier invoice from the GSTR-2B of one month and company (GST-05). A new import replaces them all. */
@Entity
@Table(name = "gst_2b_invoice")
public class Gstr2bInvoice implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    /** "2026-12". */
    @Column(nullable = false, updatable = false, columnDefinition = "bpchar(7)")
    private String period;

    @Column(name = "supplier_gstin", nullable = false, updatable = false)
    private String supplierGstin;

    @Column(name = "supplier_name", updatable = false)
    private String supplierName;

    @Column(name = "invoice_no", nullable = false, updatable = false)
    private String invoiceNo;

    @Column(name = "invoice_date", updatable = false)
    private LocalDate invoiceDate;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal taxable;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal tax;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    /** The key is always set, so this tells Spring Data to insert instead of looking for the row first. */
    @Transient
    private boolean fresh;

    protected Gstr2bInvoice() {
    }

    /** The month and company it was imported for. */
    public record Month(UUID tenantId, UUID companyId, String period) {
    }

    /** What the portal says. */
    public record Facts(String supplierGstin, String supplierName, String invoiceNo, LocalDate invoiceDate,
            BigDecimal taxable, BigDecimal tax) {
    }

    public Gstr2bInvoice(Month month, Facts facts, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = month.tenantId();
        this.companyId = month.companyId();
        this.period = month.period();
        this.supplierGstin = facts.supplierGstin();
        this.supplierName = facts.supplierName();
        this.invoiceNo = facts.invoiceNo();
        this.invoiceDate = facts.invoiceDate();
        this.taxable = facts.taxable();
        this.tax = facts.tax();
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
        this.fresh = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    public String getSupplierGstin() {
        return supplierGstin;
    }

    public String getSupplierName() {
        return supplierName;
    }

    public String getInvoiceNo() {
        return invoiceNo;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getTax() {
        return tax;
    }
}
