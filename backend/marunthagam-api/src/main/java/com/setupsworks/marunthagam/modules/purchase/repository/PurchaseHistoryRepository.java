package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/**
 * Totals and lists over purchase invoices for reports and other modules. Tax is CGST + SGST + IGST + cess on the header:
 * the invoice's own snapshot, never recomputed.
 */
public interface PurchaseHistoryRepository extends Repository<PurchaseInvoice, UUID> {

    String SCOPE = """
             i.tenant_id = :#{#s.tenantId()} and i.doc_date between :#{#s.from()} and :#{#s.to()}
               and (:#{#s.anySupplier()} = true or i.party_id = :#{#s.supplierId()})
               and (:#{#s.anyBranch()} = true or i.branch_id = :#{#s.branchId()})
            """;

    /** Drafts are not a purchase yet, so they never show. */
    String REGISTER = """
              from purchase_invoice i
              join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
             where i.status in ('POSTED', 'REVERSED') and (:#{#s.anyStatus()} = true or i.status = :#{#s.status()})
               and (lower(i.doc_no) like :#{#s.pattern()} escape '!'
                    or lower(i.supplier_invoice_no) like :#{#s.pattern()} escape '!'
                    or lower(s.name) like :#{#s.pattern()} escape '!') and
            """ + SCOPE;

    String POSTED_LINES = """
              from purchase_line l
              join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
             where i.status = 'POSTED' and
            """ + SCOPE;

    String TAX = "(i.cgst_total + i.sgst_total + i.igst_total + i.cess_total)";

    interface TotalsRow {

        long getInvoiceCount();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getDiscount();

        BigDecimal getGrandTotal();
    }

    interface InvoiceRow {

        UUID getId();

        String getDocNo();

        LocalDate getDocDate();

        UUID getSupplierId();

        String getSupplierName();

        String getSupplierInvoiceNo();

        LocalDate getSupplierInvoiceDate();

        String getStatus();

        String getBranchName();

        int getLineCount();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getDiscount();

        BigDecimal getGrandTotal();
    }

    interface ItemRow {

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getQty();

        BigDecimal getFreeQty();

        long getInvoiceCount();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getTotal();

        LocalDate getLastPurchaseDate();
    }

    interface SupplierRow {

        UUID getSupplierId();

        String getSupplierName();

        long getInvoiceCount();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getGrandTotal();

        LocalDate getLastPurchaseDate();
    }

    interface TaxTotals {

        BigDecimal getGrandTotal();

        BigDecimal getIgst();

        BigDecimal getCgst();

        BigDecimal getSgst();

        BigDecimal getCess();
    }

    interface BoughtRow {

        UUID getItemId();

        BigDecimal getQty();

        BigDecimal getTaxable();

        BigDecimal getFirstRate();

        BigDecimal getLastRate();
    }

    interface KeptInvoices {

        long getCount();

        LocalDate getNewest();
    }

    /** Posted invoices of the scope; reversed ones never count. */
    @Query(nativeQuery = true, value = """
            select count(*) as "invoiceCount", coalesce(sum(i.taxable_total), 0) as "taxable",
                   coalesce(sum(""" + TAX + """
                   ), 0) as "tax", coalesce(sum(i.discount_total), 0) as "discount",
                   coalesce(sum(i.grand_total), 0) as "grandTotal"
            """ + REGISTER + " and i.status = 'POSTED'")
    TotalsRow sumInvoices(@Param("s") PurchaseScope scope);

    @Query(nativeQuery = true, value = "select count(*) " + REGISTER)
    long countInvoices(@Param("s") PurchaseScope scope);

    /** Newest invoice date first; ties by id so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select i.id as "id", i.doc_no as "docNo", i.doc_date as "docDate", i.party_id as "supplierId",
                   s.name as "supplierName", i.supplier_invoice_no as "supplierInvoiceNo",
                   i.supplier_invoice_date as "supplierInvoiceDate", i.status as "status", b.name as "branchName",
                   (select count(*) from purchase_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id)
                       as "lineCount",
                   i.taxable_total as "taxable",
            """ + TAX + """
                    as "tax", i.discount_total as "discount", i.grand_total as "grandTotal"
            """ + REGISTER + " order by i.doc_date desc, i.id desc offset :offset limit :limit")
    List<InvoiceRow> findInvoices(@Param("s") PurchaseScope scope, @Param("offset") int offset,
            @Param("limit") int limit);

    @Query(nativeQuery = true, value = "select count(distinct l.item_id) " + POSTED_LINES)
    long countItems(@Param("s") PurchaseScope scope);

    /** Biggest taxable amount first, then name; ties by id so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select m.id as "itemId", m.code as "itemCode", m.name as "itemName", sum(l.qty) as "qty",
                   sum(l.free_qty) as "freeQty", count(distinct l.invoice_id) as "invoiceCount",
                   sum(l.taxable) as "taxable", sum(l.cgst + l.sgst + l.igst) as "tax", sum(l.line_total) as "total",
                   max(i.doc_date) as "lastPurchaseDate"
            """ + POSTED_LINES + """
             group by m.id, m.code, m.name
             order by sum(l.taxable) desc, lower(m.name), m.id offset :offset limit :limit""")
    List<ItemRow> findItems(@Param("s") PurchaseScope scope, @Param("offset") int offset, @Param("limit") int limit);

    @Query(nativeQuery = true, value = """
            select count(distinct i.party_id) from purchase_invoice i where i.status = 'POSTED' and""" + SCOPE)
    long countSuppliers(@Param("s") PurchaseScope scope);

    /** Biggest grand total first, then name; ties by id so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select s.id as "supplierId", s.name as "supplierName", count(*) as "invoiceCount",
                   sum(i.taxable_total) as "taxable", sum(""" + TAX + """
                   ) as "tax", sum(i.grand_total) as "grandTotal", max(i.doc_date) as "lastPurchaseDate"
              from purchase_invoice i
              join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
             where i.status = 'POSTED' and
            """ + SCOPE + """
             group by s.id, s.name
             order by sum(i.grand_total) desc, lower(s.name), s.id offset :offset limit :limit""")
    List<SupplierRow> findSuppliers(@Param("s") PurchaseScope scope, @Param("offset") int offset,
            @Param("limit") int limit);

    /** What posted invoices came to, with the tax by head. */
    @Query(nativeQuery = true, value = """
            select coalesce(sum(i.grand_total), 0) as "grandTotal", coalesce(sum(i.igst_total), 0) as "igst",
                   coalesce(sum(i.cgst_total), 0) as "cgst", coalesce(sum(i.sgst_total), 0) as "sgst",
                   coalesce(sum(i.cess_total), 0) as "cess"
              from purchase_invoice i where i.status = 'POSTED' and""" + SCOPE)
    TaxTotals sumTax(@Param("s") PurchaseScope scope);

    /** What these medicines were bought at, with the rate on the first and the last invoice. */
    @Query(nativeQuery = true, value = """
            select l.item_id as "itemId", sum(l.qty) as "qty", sum(l.taxable) as "taxable",
                   (array_agg(l.rate order by i.doc_date, i.created_at, l.line_no))[1] as "firstRate",
                   (array_agg(l.rate order by i.doc_date desc, i.created_at desc, l.line_no desc))[1] as "lastRate"
            """ + POSTED_LINES + " and l.item_id in (:itemIds) group by l.item_id")
    List<BoughtRow> findBought(@Param("s") PurchaseScope scope, @Param("itemIds") Collection<UUID> itemIds);

    @Query("select min(i.postedAt) from PurchaseInvoice i where i.tenantId = :tenantId")
    Optional<Instant> findFirstPosted(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select count(*) as "count", max(i.doc_date) as "newest" from purchase_invoice i
             where i.tenant_id = :tenantId""")
    KeptInvoices countKept(@Param("tenantId") UUID tenantId);

    /** Posted invoices of one supplier, oldest first. */
    @EntityGraph(attributePaths = "branch")
    @Query("""
            select i from PurchaseInvoice i
             where i.tenantId = :tenantId and i.supplier.id = :supplierId and i.status = 'POSTED'
             order by i.docDate, i.id""")
    List<PurchaseInvoice> findPosted(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    List<PurchaseInvoice> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
}
