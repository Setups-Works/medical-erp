package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderLine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The lines of purchase orders. */
public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, UUID> {

    /** {@code receivedQty}: what goods received notes brought in against the line; cancelled notes don't count. */
    interface LineRow {

        int getLineNo();

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getQty();

        BigDecimal getRate();

        BigDecimal getAmount();

        BigDecimal getReceivedQty();
    }

    interface LineCount {

        UUID getOrderId();

        long getLineCount();
    }

    @Query(nativeQuery = true, value = """
            select l.line_no as "lineNo", l.item_id as "itemId", i.code as "itemCode", i.name as "itemName",
                   l.qty as "qty", l.rate as "rate", l.amount as "amount",
                   (select coalesce(sum(a.qty), 0)
                      from goods_receipt_order_alloc a
                      join goods_receipt g on g.id = a.receipt_id and g.tenant_id = a.tenant_id
                     where a.tenant_id = l.tenant_id and a.order_line_id = l.id and g.status <> 'CANCELLED')
                       as "receivedQty"
              from purchase_order_line l
              join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.order_id = :orderId order by l.line_no""")
    List<LineRow> findLines(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId);

    interface ItemQty {

        UUID getItemId();

        BigDecimal getQty();
    }

    /** Ordered and not yet received, per medicine: issued orders less receipts, plus draft orders not yet sent. */
    @Query(nativeQuery = true, value = """
            select l.item_id as "itemId", sum(greatest(l.qty - coalesce(r.received, 0), 0)) as "qty"
              from purchase_order o
              join purchase_order_line l on l.tenant_id = o.tenant_id and l.order_id = o.id
              left join (select order_line_id, sum(qty) as received from goods_receipt_order_alloc
                          where tenant_id = :tenantId group by order_line_id) r on r.order_line_id = l.id
             where o.tenant_id = :tenantId and o.branch_id = :branchId and o.status in ('DRAFT', 'ISSUED')
             group by l.item_id""")
    List<ItemQty> sumOnOrder(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    @Query("""
            select l.orderId as orderId, count(l) as lineCount from PurchaseOrderLine l
             where l.tenantId = :tenantId and l.orderId in :ids group by l.orderId""")
    List<LineCount> lineCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** Before the new lines of a changed draft are saved. */
    @Modifying(flushAutomatically = true)
    @Query("delete from PurchaseOrderLine l where l.tenantId = :tenantId and l.orderId = :orderId")
    void deleteLines(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId);
}
