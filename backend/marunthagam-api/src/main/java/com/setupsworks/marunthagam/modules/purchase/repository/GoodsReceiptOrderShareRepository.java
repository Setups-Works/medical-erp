package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptOrderShare;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** What goods received notes count against orders (PUR-19). */
public interface GoodsReceiptOrderShareRepository extends JpaRepository<GoodsReceiptOrderShare, UUID> {

    interface OrderHead {

        UUID getId();

        String getDocNo();

        UUID getSupplierId();

        UUID getBranchId();

        String getStatus();
    }

    interface OrderRef {

        UUID getId();

        String getDocNo();
    }

    /** Locks the orders (in id order, so two receipts can't deadlock) until the note is saved. */
    @Query(nativeQuery = true, value = """
            select id as "id", doc_no as "docNo", party_id as "supplierId", branch_id as "branchId", status as "status"
              from purchase_order where tenant_id = :tenantId and id in (:orderIds) order by id for update""")
    List<OrderHead> lockOrders(@Param("tenantId") UUID tenantId, @Param("orderIds") Collection<UUID> orderIds);

    /** The orders a note received goods against, oldest first. */
    @Query(nativeQuery = true, value = """
            select o.id as "id", o.doc_no as "docNo" from purchase_order o
             where o.tenant_id = :tenantId and exists (select 1 from goods_receipt_order_alloc a
                    where a.tenant_id = :tenantId and a.receipt_id = :receiptId and a.order_id = o.id)
             order by o.doc_date, o.doc_no, o.id""")
    List<OrderRef> findOrders(@Param("tenantId") UUID tenantId, @Param("receiptId") UUID receiptId);

    /** Takes back what a note counted against its orders (before the note is changed). */
    @Modifying(flushAutomatically = true)
    @Query("delete from GoodsReceiptOrderShare s where s.tenantId = :tenantId and s.receiptId = :receiptId")
    void deleteShares(@Param("tenantId") UUID tenantId, @Param("receiptId") UUID receiptId);
}
