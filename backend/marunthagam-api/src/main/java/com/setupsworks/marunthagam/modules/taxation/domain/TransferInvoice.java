package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The GST tax invoice of a stock transfer between two GSTINs (INV-08): a copy of both parties as they were. Never edited; it can be cancelled while the goods are in transit. */
@Entity
@Table(name = "transfer_invoice")
public class TransferInvoice extends TenantScopedEntity {

    @Column(name = "transfer_id", nullable = false, updatable = false)
    private UUID transferId;

    @Column(name = "from_company_id", nullable = false, updatable = false)
    private UUID fromCompanyId;

    @Column(name = "to_company_id", nullable = false, updatable = false)
    private UUID toCompanyId;

    @Column(name = "from_branch_id", nullable = false, updatable = false)
    private UUID fromBranchId;

    @Column(name = "to_branch_id", nullable = false, updatable = false)
    private UUID toBranchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "from_name", nullable = false, updatable = false)
    private String fromName;

    @Column(name = "from_gstin", nullable = false, updatable = false)
    private String fromGstin;

    @Column(name = "from_address", nullable = false, updatable = false)
    private String fromAddress;

    @Column(name = "to_name", nullable = false, updatable = false)
    private String toName;

    @Column(name = "to_gstin", nullable = false, updatable = false)
    private String toGstin;

    @Column(name = "to_address", nullable = false, updatable = false)
    private String toAddress;

    @Column(name = "place_of_supply", nullable = false, updatable = false)
    private String placeOfSupply;

    @Column(name = "inter_state", nullable = false, updatable = false)
    private boolean interState;

    @Column(name = "taxable_total", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal taxableTotal;

    @Column(name = "cgst_total", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal cgstTotal;

    @Column(name = "sgst_total", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal sgstTotal;

    @Column(name = "igst_total", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal igstTotal;

    @Column(name = "grand_total", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal grandTotal;

    @Column(nullable = false)
    private String status;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    protected TransferInvoice() {
    }

    /** One end of the transfer as it is today; the invoice keeps a copy. */
    public record Site(UUID branchId, UUID companyId, String legalName, String gstin, String address) {
    }

    public record Totals(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    /** Posted at once. The goods are taxed where the receiver is registered. */
    public TransferInvoice(UUID tenantId, UUID transferId, Site from, Site to, UUID fyId, String docNo, LocalDate docDate,
            boolean interState, Totals totals, UUID by, Instant now) {
        super(tenantId, by, now);
        this.transferId = transferId;
        this.fromCompanyId = from.companyId();
        this.toCompanyId = to.companyId();
        this.fromBranchId = from.branchId();
        this.toBranchId = to.branchId();
        this.fyId = fyId;
        this.docNo = docNo;
        this.docDate = docDate;
        this.fromName = from.legalName();
        this.fromGstin = from.gstin();
        this.fromAddress = from.address();
        this.toName = to.legalName();
        this.toGstin = to.gstin();
        this.toAddress = to.address();
        this.placeOfSupply = to.gstin().substring(0, 2);
        this.interState = interState;
        this.taxableTotal = totals.taxable();
        this.cgstTotal = totals.cgst();
        this.sgstTotal = totals.sgst();
        this.igstTotal = totals.igst();
        this.grandTotal = totals.taxable().add(totals.cgst()).add(totals.sgst()).add(totals.igst());
        this.status = "POSTED";
    }

    public boolean isPosted() {
        return "POSTED".equals(status);
    }

    public void cancel(String reason, UUID by, Instant now) {
        if (!isPosted()) {
            throw new IllegalStateException("Only a posted invoice can be cancelled");
        }
        this.status = "CANCELLED";
        this.cancelReason = reason;
        this.cancelledAt = now.truncatedTo(ChronoUnit.MICROS);
        this.cancelledBy = by;
        touched(by, now);
    }

    public UUID getTransferId() {
        return transferId;
    }

    public UUID getFromCompanyId() {
        return fromCompanyId;
    }

    public UUID getToCompanyId() {
        return toCompanyId;
    }

    public UUID getFromBranchId() {
        return fromBranchId;
    }

    public UUID getToBranchId() {
        return toBranchId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public String getFromName() {
        return fromName;
    }

    public String getFromGstin() {
        return fromGstin;
    }

    public String getFromAddress() {
        return fromAddress;
    }

    public String getToName() {
        return toName;
    }

    public String getToGstin() {
        return toGstin;
    }

    public String getToAddress() {
        return toAddress;
    }

    public String getPlaceOfSupply() {
        return placeOfSupply;
    }

    public boolean isInterState() {
        return interState;
    }

    public BigDecimal getTaxableTotal() {
        return taxableTotal;
    }

    public BigDecimal getCgstTotal() {
        return cgstTotal;
    }

    public BigDecimal getSgstTotal() {
        return sgstTotal;
    }

    public BigDecimal getIgstTotal() {
        return igstTotal;
    }

    public BigDecimal getGrandTotal() {
        return grandTotal;
    }

    public String getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
