package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** GST facts of purchase invoices (GST-11): headers with branch and supplier, then the lines with the medicine's HSN. */
public interface PurchaseGstRepository extends Repository<PurchaseInvoice, UUID> {

    String HEADER = """
            select i.id as "id", i.doc_no as "docNo", i.doc_date as "docDate",
                   i.supplier_invoice_no as "supplierInvoiceNo", i.supplier_invoice_date as "supplierInvoiceDate",
                   i.status as "status", i.branch_id as "branchId", b.name as "branchName",
                   b.state_code as "branchStateCode", i.party_id as "supplierId", p.name as "supplierName",
                   p.gstin as "supplierGstin", p.state_code as "supplierStateCode", i.taxable_total as "taxableTotal",
                   i.cgst_total as "cgstTotal", i.sgst_total as "sgstTotal", i.igst_total as "igstTotal",
                   i.cess_total as "cessTotal", i.round_off as "roundOff", i.grand_total as "grandTotal"
              from purchase_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id =
            """;

    String RANGE = """
             i.doc_date between :#{#s.from()} and :#{#s.to()}
               and (:anyStatus = true or i.status in (:statuses))
               and (:#{#s.anyBranch()} = true or i.branch_id = :#{#s.branchId()})
            """;

    interface Header {

        UUID getId();

        String getDocNo();

        LocalDate getDocDate();

        String getSupplierInvoiceNo();

        LocalDate getSupplierInvoiceDate();

        String getStatus();

        UUID getBranchId();

        String getBranchName();

        String getBranchStateCode();

        UUID getSupplierId();

        String getSupplierName();

        String getSupplierGstin();

        String getSupplierStateCode();

        BigDecimal getTaxableTotal();

        BigDecimal getCgstTotal();

        BigDecimal getSgstTotal();

        BigDecimal getIgstTotal();

        BigDecimal getCessTotal();

        BigDecimal getRoundOff();

        BigDecimal getGrandTotal();
    }

    interface Line {

        UUID getInvoiceId();

        int getLineNo();

        UUID getItemId();

        String getItemName();

        String getHsn();

        BigDecimal getTaxable();

        BigDecimal getGstRate();

        BigDecimal getCgst();

        BigDecimal getSgst();

        BigDecimal getIgst();

        BigDecimal getLineTotal();
    }

    @Query(nativeQuery = true, value = """
            select count(*) from purchase_invoice i where i.tenant_id = :#{#s.tenantId()} and""" + RANGE)
    long count(@Param("s") PurchaseScope scope, @Param("anyStatus") boolean anyStatus,
            @Param("statuses") Collection<String> statuses);

    @Query(nativeQuery = true, value = HEADER + " :#{#s.tenantId()} and " + RANGE
            + " order by i.doc_date, i.doc_no, i.id limit :limit")
    List<Header> findInvoices(@Param("s") PurchaseScope scope, @Param("anyStatus") boolean anyStatus,
            @Param("statuses") Collection<String> statuses, @Param("limit") int limit);

    @Query(nativeQuery = true, value = HEADER + " :tenantId and i.id = :id")
    Optional<Header> findInvoice(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query(nativeQuery = true, value = """
            select l.invoice_id as "invoiceId", l.line_no as "lineNo", l.item_id as "itemId", it.name as "itemName",
                   it.hsn_code as "hsn", l.taxable as "taxable", l.gst_rate as "gstRate", l.cgst as "cgst",
                   l.sgst as "sgst", l.igst as "igst", l.line_total as "lineTotal"
              from purchase_line l
              join item it on it.id = l.item_id and it.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.invoice_id in (:invoiceIds)
             order by l.invoice_id, l.line_no""")
    List<Line> findLines(@Param("tenantId") UUID tenantId, @Param("invoiceIds") Collection<UUID> invoiceIds);
}
