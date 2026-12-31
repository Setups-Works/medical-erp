package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Order fulfilment (WHS-02): what is still pending on confirmed orders, from the live invoice lines that name an order line. */
public interface OrderFulfilmentRepository extends Repository<SalesOrder, UUID> {

    interface PendingOrder {

        UUID getId();

        String getDocNo();

        LocalDate getDocDate();

        UUID getBranchId();

        String getBranchName();

        String getCustomerName();

        long getLines();

        long getPendingLines();

        BigDecimal getOrdered();

        BigDecimal getInvoiced();

        long getVersion();
    }

    interface OrderLine {

        UUID getId();

        int getLineNo();

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getQty();

        BigDecimal getFreeQty();

        BigDecimal getRate();

        BigDecimal getDiscountPct();

        BigDecimal getInvoicedQty();

        BigDecimal getInvoicedFree();
    }

    /** What live invoices hold of order line {@code ol}. */
    String INVOICED = """
            \sjoin lateral (select coalesce(sum(sl.qty) filter (where not sl.order_free), 0) as qty,
                                  coalesce(sum(sl.qty) filter (where sl.order_free), 0) as free_qty
                             from sales_line sl join sales_invoice si on si.id = sl.invoice_id and si.tenant_id = sl.tenant_id
                            where sl.tenant_id = ol.tenant_id and sl.order_line_id = ol.id and si.status <> 'CANCELLED') inv on true\s""";

    /** Confirmed orders with something pending. {@code pattern}: "%" finds all. */
    String PENDING = """
            from sales_order o join sales_order_line ol on ol.order_id = o.id and ol.tenant_id = o.tenant_id
              join branch br on br.id = o.branch_id and br.tenant_id = o.tenant_id
              join party p on p.id = o.party_id and p.tenant_id = o.tenant_id""" + INVOICED + """
             where o.tenant_id = :tenantId and o.status = 'CONFIRMED' and o.branch_id in (:branchIds)
               and (:anyCustomer or o.party_id = :customerId)
               and (lower(o.doc_no) like :pattern escape '!' or lower(p.name) like :pattern escape '!')
             group by o.id, br.name, p.name having count(*) filter (where ol.qty + ol.free_qty > inv.qty + inv.free_qty) > 0\s""";

    /** Oldest order first: the one that has waited longest is picked first. */
    @Query(nativeQuery = true, countQuery = "select count(*) from (select o.id " + PENDING + ") x", value = """
            select o.id, o.doc_no as "docNo", o.doc_date as "docDate", o.branch_id as "branchId", br.name as "branchName",
                   p.name as "customerName", count(*) as lines,
                   count(*) filter (where ol.qty + ol.free_qty > inv.qty + inv.free_qty) as "pendingLines",
                   sum(ol.qty + ol.free_qty) as ordered, sum(inv.qty + inv.free_qty) as invoiced, o.version\s""" + PENDING
            + "order by o.doc_date, o.created_at, o.id")
    Page<PendingOrder> findPending(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("anyCustomer") boolean anyCustomer, @Param("customerId") UUID customerId, @Param("pattern") String pattern,
            Pageable at);

    @Query(nativeQuery = true, value = """
            select ol.id, ol.line_no as "lineNo", ol.item_id as "itemId", i.code as "itemCode", i.name as "itemName", ol.qty,
                   ol.free_qty as "freeQty", ol.rate, ol.discount_pct as "discountPct", inv.qty as "invoicedQty",
                   inv.free_qty as "invoicedFree"
              from sales_order_line ol join item i on i.id = ol.item_id""" + INVOICED
            + "where ol.tenant_id = :tenantId and ol.order_id = :orderId order by ol.line_no")
    List<OrderLine> findLines(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = "update sales_invoice set sales_order_id = :orderId where tenant_id = :tenantId and id = :invoiceId")
    void linkInvoice(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId, @Param("orderId") UUID orderId);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update sales_line set order_line_id = :orderLineId, order_free = :free
             where tenant_id = :tenantId and invoice_id = :invoiceId and line_no = :lineNo""")
    void linkLine(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId, @Param("lineNo") int lineNo,
            @Param("orderLineId") UUID orderLineId, @Param("free") boolean free);
}
