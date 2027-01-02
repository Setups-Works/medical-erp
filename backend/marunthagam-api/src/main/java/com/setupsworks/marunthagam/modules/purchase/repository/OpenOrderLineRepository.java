package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/**
 * Order lines with something still to come (PUR-19): issued orders only; what cancelled goods received notes counted
 * against a line does not count.
 */
public interface OpenOrderLineRepository extends Repository<PurchaseInvoice, UUID> {

    interface OpenLine {

        UUID getOrderLineId();

        UUID getOrderId();

        String getOrderNo();

        LocalDate getOrderDate();

        LocalDate getExpectedDate();

        UUID getSupplierId();

        String getSupplierName();

        UUID getBranchId();

        String getBranchName();

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getOrderedQty();

        BigDecimal getReceivedQty();

        BigDecimal getPendingQty();

        BigDecimal getRate();
    }

    String COLUMNS = """
            select l.id as "orderLineId", o.id as "orderId", o.doc_no as "orderNo", o.doc_date as "orderDate",
                   o.expected_date as "expectedDate", o.party_id as "supplierId", p.name as "supplierName",
                   o.branch_id as "branchId", b.name as "branchName", l.item_id as "itemId", i.code as "itemCode",
                   i.name as "itemName", l.qty as "orderedQty", r.qty as "receivedQty", l.qty - r.qty as "pendingQty",
                   l.rate as "rate"
            """;
    String OPEN = """
             from purchase_order_line l
             join purchase_order o on o.id = l.order_id and o.tenant_id = l.tenant_id
             join party p on p.id = o.party_id and p.tenant_id = o.tenant_id
             join branch b on b.id = o.branch_id and b.tenant_id = o.tenant_id
             join item i on i.id = l.item_id
             left join lateral (
                 select coalesce(sum(a.qty), 0) as qty
                   from goods_receipt_order_alloc a
                   join goods_receipt g on g.id = a.receipt_id and g.tenant_id = a.tenant_id
                  where a.tenant_id = l.tenant_id and a.order_line_id = l.id and g.status <> 'CANCELLED') r on true
            where o.status = 'ISSUED' and l.qty > r.qty
            """;
    String FILTER = """
              and l.tenant_id = :#{#f.tenantId()}
              and (:#{#f.anySupplier()} = true or o.party_id = :#{#f.supplierId()})
              and (:#{#f.anyBranch()} = true or o.branch_id = :#{#f.branchId()})
              and (:#{#f.anyOrder()} = true or o.id in (:#{#f.orderIds()}))
              and (lower(i.name) like :#{#f.pattern()} escape '!' or lower(i.code) like :#{#f.pattern()} escape '!'
                   or lower(o.doc_no) like :#{#f.pattern()} escape '!')
            """;

    @Query(nativeQuery = true, value = "select count(*)" + OPEN + FILTER)
    long countLines(@Param("f") OpenLineFilter filter);

    /** Grouped for reading: supplier, then the oldest order first, then the order's own line order. */
    @Query(nativeQuery = true, value = COLUMNS + OPEN + FILTER
            + " order by lower(p.name), o.party_id, o.doc_date, o.doc_no, o.id, l.line_no offset :offset limit :size")
    List<OpenLine> findLines(@Param("f") OpenLineFilter filter, @Param("offset") long offset, @Param("size") int size);

    /** Every open line of these orders, oldest order first (the order allocation fills them in). */
    @Query(nativeQuery = true, value = COLUMNS + OPEN
            + " and l.tenant_id = :tenantId and o.id in (:orderIds) order by o.doc_date, o.doc_no, o.id, l.line_no")
    List<OpenLine> findLinesOf(@Param("tenantId") UUID tenantId, @Param("orderIds") Collection<UUID> orderIds);

    /** Issued orders with at least one line still to come. */
    @Query(nativeQuery = true, value = "select count(distinct o.id)" + OPEN + " and l.tenant_id = :tenantId")
    long countOrders(@Param("tenantId") UUID tenantId);
}
