package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryOrder;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryOrderEvent;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryOrderRepository extends JpaRepository<DeliveryOrder, UUID> {

    interface CashHeld {

        UUID getRiderId();

        BigDecimal getAmount();
    }

    String UNSETTLED = """
            where o.tenantId = :tenantId and o.status = DELIVERED and o.cashOnDelivery and o.settlementId is null\s""";

    /** Those still to finish first, then the newest. */
    @Query("""
            select o from DeliveryOrder o where o.tenantId = :tenantId and o.branchId = :branchId
             order by case when o.status in (DELIVERED, CANCELLED) then 1 else 0 end, o.createdAt desc""")
    List<DeliveryOrder> findBoard(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, Pageable at);

    Optional<DeliveryOrder> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from DeliveryOrder o where o.tenantId = :tenantId and o.id = :id")
    Optional<DeliveryOrder> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The cash each rider of a branch has collected and not handed over. */
    @Query("select o.riderId as riderId, sum(o.amount) as amount from DeliveryOrder o " + UNSETTLED
            + "and o.branchId = :branchId group by o.riderId")
    List<CashHeld> findCashHeld(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    @Query("select sum(o.amount) from DeliveryOrder o " + UNSETTLED + "and o.riderId = :riderId")
    Optional<BigDecimal> cashHeldBy(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId);

    @Modifying
    @Query("update DeliveryOrder o set o.settlementId = :settlementId, o.updatedAt = :now, o.updatedBy = :by " + UNSETTLED
            + "and o.riderId = :riderId")
    void settle(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId, @Param("settlementId") UUID settlementId,
            @Param("by") UUID by, @Param("now") Instant now);

    /** What a posted bill of the branch comes to. */
    @Query(nativeQuery = true, value = """
            select grand_total from sales_invoice
             where tenant_id = :tenantId and branch_id = :branchId and doc_no = :docNo and status = 'POSTED'
             order by doc_date desc limit 1""")
    Optional<BigDecimal> findBillTotal(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("docNo") String docNo);

    @Query("""
            select o.number from DeliveryOrder o where o.tenantId = :tenantId and o.riderId = :riderId and o.status = OUT
             order by o.number""")
    List<Long> findNumbersOut(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId);

    /** What the customer may see: whom the shop chose, and how often that changed, is its own business. */
    @Query("""
            select e from DeliveryOrderEvent e where e.tenantId = :tenantId and e.order.id = :orderId and e.status <> ASSIGNED
             order by e.at, e.id""")
    List<DeliveryOrderEvent> findSteps(@Param("tenantId") UUID tenantId, @Param("orderId") UUID orderId);
}
