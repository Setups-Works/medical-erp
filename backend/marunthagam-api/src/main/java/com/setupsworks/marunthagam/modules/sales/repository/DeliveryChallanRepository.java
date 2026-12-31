package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryChallanRepository extends JpaRepository<DeliveryChallan, UUID> {

    /** {@code pattern}: "%" finds all; an "any" flag switches its filter off, and the value beside it is then not looked at. */
    record Filter(Collection<DeliveryChallanStatus> states, boolean anyCustomer, UUID customerId, boolean anyBranch, UUID branchId,
            boolean anyOrder, UUID orderId, String pattern, LocalDate from, LocalDate to) {
    }

    /** An order line with how much of it is already on live challans, for "what is left to pack". */
    interface OrderLineLeft {

        UUID getOrderLineId();

        int getLineNo();

        UUID getItemId();

        String getItemCode();

        String getItemName();

        BigDecimal getQty();

        BigDecimal getFreeQty();

        BigDecimal getPackedQty();

        BigDecimal getPackedFreeQty();
    }

    /** Parcels waiting to go, and the ones that left or arrived in a time. */
    interface StageCounts {

        long getToDispatch();

        long getDispatched();

        long getDelivered();
    }

    interface TrackCounts {

        long getPacked();

        long getInTransit();

        long getLate();

        long getDelivered();
    }

    interface PodCounts {

        long getAwaiting();

        long getDelivered();
    }

    /** Newest first; ties by creation then id, so pages never overlap. */
    @EntityGraph(attributePaths = { "branch", "order", "customer", "transporter", "invoice" })
    @Query("""
            select c from DeliveryChallan c join c.customer p join c.order o
             where c.tenantId = :tenantId and c.status in :#{#f.states()}
               and (:#{#f.anyCustomer()} = true or p.id = :#{#f.customerId()})
               and (:#{#f.anyBranch()} = true or c.branch.id = :#{#f.branchId()})
               and (:#{#f.anyOrder()} = true or o.id = :#{#f.orderId()})
               and (lower(c.docNo) like :#{#f.pattern()} escape '!' or lower(o.docNo) like :#{#f.pattern()} escape '!'
                    or lower(p.name) like :#{#f.pattern()} escape '!' or lower(coalesce(c.lrNo, '')) like :#{#f.pattern()} escape '!')
               and c.docDate between :#{#f.from()} and :#{#f.to()}
             order by c.docDate desc, c.createdAt desc, c.id desc""")
    Page<DeliveryChallan> search(@Param("tenantId") UUID tenantId, @Param("f") Filter f, Pageable at);

    /** {@code since}: only the ones that are where they are since then or longer. The order comes with the page. */
    @EntityGraph(attributePaths = { "branch", "order", "customer", "transporter", "invoice" })
    @Query("""
            select c from DeliveryChallan c join c.customer p join c.order o
             where c.tenantId = :tenantId and c.status in :states and c.since <= :since
               and (lower(c.docNo) like :pattern escape '!' or lower(p.name) like :pattern escape '!'
                    or lower(coalesce(c.lrNo, '')) like :pattern escape '!' or lower(o.docNo) like :pattern escape '!')""")
    Page<DeliveryChallan> track(@Param("tenantId") UUID tenantId, @Param("states") Collection<DeliveryChallanStatus> states,
            @Param("since") Instant since, @Param("pattern") String pattern, Pageable at);

    /** The delivery acknowledgement register. The order comes with the page. */
    @EntityGraph(attributePaths = { "branch", "order", "customer", "transporter", "invoice" })
    @Query("""
            select c from DeliveryChallan c
             where c.tenantId = :tenantId and c.status in :states and (:anyCustomer = true or c.customer.id = :customerId)
               and c.docDate between :from and :to""")
    Page<DeliveryChallan> findSent(@Param("tenantId") UUID tenantId, @Param("states") Collection<DeliveryChallanStatus> states,
            @Param("anyCustomer") boolean anyCustomer, @Param("customerId") UUID customerId, @Param("from") LocalDate from,
            @Param("to") LocalDate to, Pageable at);

    Optional<DeliveryChallan> findByTenantIdAndId(UUID tenantId, UUID id);

    /** The challan an Idempotency-Key already made. */
    Optional<DeliveryChallan> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Lets one request with this key at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    /** Holds the challan until the transaction ends, so two changes can't interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from DeliveryChallan c where c.tenantId = :tenantId and c.id = :id")
    Optional<DeliveryChallan> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Challans of an order whose goods have left and that no live invoice billed yet, oldest first. */
    @Query("""
            select c from DeliveryChallan c left join c.invoice i
             where c.tenantId = :tenantId and c.order.id = :orderId and c.status in (DISPATCHED, DELIVERED)
               and (i.id is null or i.status = 'CANCELLED')
             order by c.docDate, c.createdAt, c.id""")
    List<DeliveryChallan> findBillable(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId);

    /** Whether this invoice was made with this Idempotency-Key (a retried request). */
    @Query("select count(i) > 0 from SalesInvoice i where i.tenantId = :tenantId and i.id = :invoiceId and i.idempotencyKey = :key")
    boolean invoiceHasKey(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId, @Param("key") UUID key);

    /** The order's lines with what live (not cancelled) challans have already taken. */
    @Query(nativeQuery = true, value = """
            select ol.id as "orderLineId", ol.line_no as "lineNo", ol.item_id as "itemId", i.code as "itemCode",
                   i.name as "itemName", ol.qty, ol.free_qty as "freeQty", packed.qty as "packedQty",
                   packed.free_qty as "packedFreeQty"
              from sales_order_line ol
              join item i on i.id = ol.item_id and i.tenant_id = ol.tenant_id
              join lateral (select coalesce(sum(cl.qty), 0) as qty, coalesce(sum(cl.free_qty), 0) as free_qty
                              from delivery_challan_line cl
                              join delivery_challan c on c.id = cl.challan_id and c.tenant_id = cl.tenant_id
                             where cl.tenant_id = ol.tenant_id and cl.order_line_id = ol.id and c.status <> 'CANCELLED') packed on true
             where ol.tenant_id = :tenantId and ol.order_id = :orderId order by ol.line_no""")
    List<OrderLineLeft> findOrderLinesLeft(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId);

    @Query("""
            select count(c) filter (where c.status = PACKED) as toDispatch,
                   count(c) filter (where c.dispatchedAt >= :from and c.dispatchedAt < :to) as dispatched,
                   count(c) filter (where c.deliveredAt >= :from and c.deliveredAt < :to) as delivered
              from DeliveryChallan c where c.tenantId = :tenantId""")
    StageCounts countStages(@Param("tenantId") UUID tenantId, @Param("from") Instant from, @Param("to") Instant to);

    /** {@code lateSince}: open since then or longer is late. {@code deliveredFrom}: how far back delivered ones count. */
    @Query("""
            select count(c) filter (where c.status = PACKED) as packed, count(c) filter (where c.status = DISPATCHED) as inTransit,
                   count(c) filter (where c.status in (PACKED, DISPATCHED) and c.since <= :lateSince) as late,
                   count(c) filter (where c.status = DELIVERED and c.deliveredAt >= :deliveredFrom) as delivered
              from DeliveryChallan c where c.tenantId = :tenantId""")
    TrackCounts countTracked(@Param("tenantId") UUID tenantId, @Param("lateSince") Instant lateSince, @Param("deliveredFrom") Instant deliveredFrom);

    @Query("""
            select count(c) filter (where c.status = DISPATCHED) as awaiting, count(c) filter (where c.status = DELIVERED) as delivered
              from DeliveryChallan c where c.tenantId = :tenantId""")
    PodCounts countSent(@Param("tenantId") UUID tenantId);
}
