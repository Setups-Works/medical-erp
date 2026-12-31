package com.setupsworks.marunthagam.modules.taxation.domain;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** An inward supply taxed under reverse charge and its self-invoice (GST-12). The screen chooses the id. Never edited, only cancelled. */
@Entity
@IdClass(RcmSupply.Key.class)
@Table(name = "gst_rcm_supply")
public class RcmSupply implements Persistable<RcmSupply.Key> {

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    private UUID id;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(nullable = false, updatable = false)
    private String fy;

    @Column(nullable = false, updatable = false)
    private int seq;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "supplier_name", nullable = false, updatable = false)
    private String supplierName;

    @Column(name = "supplier_gstin", updatable = false)
    private String supplierGstin;

    @Column(nullable = false, updatable = false)
    private String description;

    @Column(name = "hsn_sac", nullable = false, updatable = false)
    private String hsnSac;

    @Column(name = "inter_state", nullable = false, updatable = false)
    private boolean interState;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal taxable;

    @Column(name = "gst_rate", nullable = false, updatable = false, precision = 6, scale = 3)
    private BigDecimal gstRate;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal cgst;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal sgst;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal igst;

    @Column(nullable = false)
    private String status;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "input_credit", nullable = false, updatable = false)
    private boolean inputCredit;

    /** The key is always set, so this tells Spring Data to insert instead of looking for the row first. */
    @Transient
    private boolean fresh;

    protected RcmSupply() {
    }

    public record Key(UUID tenantId, UUID id) implements Serializable {
    }

    /** What was bought, from whom. Already checked. */
    public record Purchase(LocalDate docDate, String supplierName, String supplierGstin, String description, String hsnSac,
            boolean interState, BigDecimal taxable, BigDecimal gstRate) {
    }

    /** The self-invoice's place in its company's numbers of a financial year. */
    public record Number(String fy, int seq) {

        public String text() {
            return "RCM/" + fy + "/" + String.format("%04d", seq);
        }
    }

    /** Posted at once. The tax is rounded to paise: IGST across states, else CGST and SGST in equal halves. */
    public RcmSupply(Key key, UUID branchId, UUID companyId, Number number, Purchase purchase, boolean inputCredit, UUID by,
            Instant now) {
        this.tenantId = key.tenantId();
        this.id = key.id();
        this.branchId = branchId;
        this.companyId = companyId;
        this.fy = number.fy();
        this.seq = number.seq();
        this.docNo = number.text();
        this.docDate = purchase.docDate();
        this.supplierName = purchase.supplierName();
        this.supplierGstin = purchase.supplierGstin();
        this.description = purchase.description();
        this.hsnSac = purchase.hsnSac();
        this.interState = purchase.interState();
        this.taxable = purchase.taxable();
        this.gstRate = purchase.gstRate();
        BigDecimal half = gstRate.divide(BigDecimal.valueOf(200));
        this.igst = interState ? tax(half.multiply(BigDecimal.valueOf(2))) : BigDecimal.ZERO;
        this.cgst = interState ? BigDecimal.ZERO : tax(half);
        this.sgst = cgst;
        this.status = "POSTED";
        this.inputCredit = inputCredit;
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
        this.fresh = true;
    }

    private BigDecimal tax(BigDecimal part) {
        return taxable.multiply(part).setScale(2, RoundingMode.HALF_UP);
    }

    public boolean isPosted() {
        return "POSTED".equals(status);
    }

    public void cancel(String reason, Instant now) {
        this.status = "CANCELLED";
        this.cancelReason = reason;
        this.cancelledAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public Key getId() {
        return new Key(tenantId, id);
    }

    public UUID getDocId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public String getSupplierName() {
        return supplierName;
    }

    public String getSupplierGstin() {
        return supplierGstin;
    }

    public String getDescription() {
        return description;
    }

    public String getHsnSac() {
        return hsnSac;
    }

    public boolean isInterState() {
        return interState;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getGstRate() {
        return gstRate;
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

    public String getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public boolean isInputCredit() {
        return inputCredit;
    }
}
