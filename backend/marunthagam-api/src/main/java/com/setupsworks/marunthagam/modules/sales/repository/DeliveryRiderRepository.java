package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryRider;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryRiderRepository extends FleetRecordRepository<DeliveryRider> {

    /** {@code averageMinutes}: from leaving to delivery; null when nothing was delivered. */
    interface Performance {

        UUID getRiderId();

        String getName();

        long getDelivered();

        long getFailed();

        Long getAverageMinutes();

        BigDecimal getCashCollected();

        BigDecimal getCashHeld();
    }

    /** A trip that failed counts against the rider who made it. */
    @Query(nativeQuery = true, value = """
            with ended as (
                select e.rider_id, e.order_id, e.status, e.at,
                       (select max(o.at) from delivery_order_event o where o.tenant_id = e.tenant_id and o.order_id = e.order_id
                           and o.rider_id = e.rider_id and o.status = 'OUT' and o.at <= e.at) as left_at
                  from delivery_order_event e
                 where e.tenant_id = :tenantId and e.status in ('DELIVERED', 'FAILED') and e.at >= :from and e.at < :until)
            select r.id as "riderId", r.name, count(d.order_id) filter (where d.status = 'DELIVERED') as delivered,
                   count(d.order_id) filter (where d.status = 'FAILED') as failed,
                   cast(round(avg(extract(epoch from d.at - d.left_at) / 60) filter (where d.status = 'DELIVERED')) as bigint) as "averageMinutes",
                   coalesce(sum(o.amount) filter (where d.status = 'DELIVERED' and o.cash_on_delivery), 0) as "cashCollected",
                   coalesce((select sum(h.amount) from delivery_order h where h.tenant_id = r.tenant_id and h.rider_id = r.id
                       and h.status = 'DELIVERED' and h.cash_on_delivery and h.settlement_id is null), 0) as "cashHeld"
              from delivery_rider r
              left join ended d on d.rider_id = r.id
              left join delivery_order o on o.tenant_id = r.tenant_id and o.id = d.order_id
             where r.tenant_id = :tenantId and r.branch_id = :branchId
             group by r.tenant_id, r.id, r.name, r.is_active
            having r.is_active or count(d.order_id) > 0
             order by delivered desc, lower(r.name)""")
    List<Performance> findPerformance(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("from") Instant from, @Param("until") Instant until);

    boolean existsByTenantIdAndBranchIdAndPhone(UUID tenantId, UUID branchId, String phone);

    boolean existsByTenantIdAndBranchIdAndIdAndActiveTrue(UUID tenantId, UUID branchId, UUID id);

    /** Holds the rider until the transaction ends: their cash and position are settled by one request at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from DeliveryRider r where r.tenantId = :tenantId and r.id = :id")
    Optional<DeliveryRider> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
