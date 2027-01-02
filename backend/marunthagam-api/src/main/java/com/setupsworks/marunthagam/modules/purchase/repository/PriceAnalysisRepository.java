package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** What posted purchases paid for a medicine over time. Read only; the earlier rate is that of the purchase before. */
public interface PriceAnalysisRepository extends Repository<PurchaseInvoice, UUID> {

    interface ItemRow {

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getLowestRate();

        BigDecimal getHighestRate();

        BigDecimal getLatestRate();

        UUID getLatestSupplierId();

        String getLatestSupplierName();

        LocalDate getLatestDate();

        long getSupplierCount();

        long getPurchaseCount();

        BigDecimal getPreviousRate();
    }

    interface HistoryRow {

        UUID getSupplierId();

        String getSupplierName();

        UUID getInvoiceId();

        String getDocNo();

        String getSupplierInvoiceNo();

        LocalDate getInvoiceDate();

        BigDecimal getRate();

        BigDecimal getQty();

        BigDecimal getPreviousRate();
    }

    String POSTED = """
             from purchase_line l
             join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
             join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
             join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
            where l.tenant_id = :#{#scope.tenantId()} and i.status = 'POSTED'
              and (:#{#scope.anyItem()} = true or l.item_id = :#{#scope.itemId()})
              and (:#{#scope.anySupplier()} = true or i.party_id = :#{#scope.supplierId()})
              and (:#{#scope.anyBranch()} = true or i.branch_id = :#{#scope.branchId()})
              and i.doc_date between :#{#scope.from()} and :#{#scope.to()}
            """;
    String SEARCH = """
              and (lower(m.name) like :#{#scope.pattern()} escape '!' or lower(m.code) like :#{#scope.pattern()} escape '!')
            """;

    @Query(nativeQuery = true, value = "select count(distinct l.item_id)" + POSTED + SEARCH)
    long countItems(@Param("scope") PriceScope scope);

    /** By medicine name; ties by id so pages never overlap. */
    @Query(nativeQuery = true, value = """
            with purchased as (
              select l.item_id, m.code, m.name, l.rate, i.doc_date, i.party_id as supplier_id, s.name as supplier_name,
                     lag(l.rate) over (partition by l.item_id
                                       order by i.doc_date, i.posted_at, i.id, l.line_no) as previous_rate,
                     row_number() over (partition by l.item_id
                                        order by i.doc_date desc, i.posted_at desc, i.id desc, l.line_no desc) as nth
            """ + POSTED + SEARCH + """
            ), totals as (
              select item_id, min(rate) as lowest, max(rate) as highest, count(distinct supplier_id) as suppliers,
                     count(*) as purchases
                from purchased group by item_id)
            select p.item_id as "itemId", p.code as "itemCode", p.name as "itemName", t.lowest as "lowestRate",
                   t.highest as "highestRate", p.rate as "latestRate", p.supplier_id as "latestSupplierId",
                   p.supplier_name as "latestSupplierName", p.doc_date as "latestDate", t.suppliers as "supplierCount",
                   t.purchases as "purchaseCount", p.previous_rate as "previousRate"
              from purchased p join totals t on t.item_id = p.item_id
             where p.nth = 1
             order by lower(p.name), p.item_id
             offset :offset limit :size""")
    List<ItemRow> findItems(@Param("scope") PriceScope scope, @Param("offset") long offset, @Param("size") int size);

    @Query(nativeQuery = true, value = "select count(*)" + POSTED)
    long countHistory(@Param("scope") PriceScope scope);

    @Query(nativeQuery = true, value = """
            select i.party_id as "supplierId", s.name as "supplierName", i.id as "invoiceId", i.doc_no as "docNo",
                   i.supplier_invoice_no as "supplierInvoiceNo", i.doc_date as "invoiceDate", l.rate as "rate",
                   l.qty as "qty", lag(l.rate) over (partition by l.item_id
                                     order by i.doc_date, i.posted_at, i.id, l.line_no) as "previousRate"
            """ + POSTED + """
             order by i.doc_date desc, i.posted_at desc, i.id desc, l.line_no desc
             offset :offset limit :size""")
    List<HistoryRow> findHistory(@Param("scope") PriceScope scope, @Param("offset") long offset,
            @Param("size") int size);

    /** Medicines whose last posted purchase rate differs from the purchase before it. */
    @Query(nativeQuery = true, value = """
            select count(*) from (
              select l.rate, lead(l.rate) over w as earlier, row_number() over w as nth
                from purchase_line l
                join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
               where l.tenant_id = :tenantId and i.status = 'POSTED'
              window w as (partition by l.item_id
                           order by i.doc_date desc, i.posted_at desc, i.id desc, l.line_no desc)) r
             where r.nth = 1 and r.earlier is not null and r.rate <> r.earlier""")
    long countChangedItems(@Param("tenantId") UUID tenantId);
}
