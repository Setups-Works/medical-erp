package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryTrackingLink;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tracking links, rider links and the last position of a rider. The reads by token run before a tenant is known. */
public interface DeliveryTrackingRepository extends JpaRepository<DeliveryTrackingLink, String> {

    /** {@code toPay}: null once finished or when nothing is to pay. Position: only while the order is out, and fresh. */
    interface Tracked {

        UUID getTenantId();

        UUID getOrderId();

        String getBusinessName();

        String getShopPhone();

        long getNumber();

        String getStatus();

        String getRiderName();

        BigDecimal getToPay();

        BigDecimal getLatitude();

        BigDecimal getLongitude();

        Instant getLocationAt();

        Instant getExpiresAt();
    }

    interface LinkedRider {

        UUID getTenantId();

        UUID getRiderId();

        String getRiderName();

        String getBusinessName();
    }

    @Query(nativeQuery = true, value = """
            select l.tenant_id as "tenantId", o.id as "orderId", t.name as "businessName", b.phone as "shopPhone", o.number,
                   o.status, r.name as "riderName",
                   case when o.cash_on_delivery and o.status not in ('DELIVERED', 'CANCELLED') then o.amount end as "toPay",
                   p.latitude, p.longitude, p.at as "locationAt", l.expires_at as "expiresAt"
              from delivery_tracking_link l
              join delivery_order o on o.id = l.order_id and o.tenant_id = l.tenant_id
              join tenant t on t.id = l.tenant_id
              join branch b on b.id = o.branch_id
              left join delivery_rider r on r.id = o.rider_id and r.tenant_id = o.tenant_id and o.status in ('ASSIGNED', 'OUT')
              left join delivery_rider_location p on p.rider_id = r.id and p.tenant_id = r.tenant_id
                     and o.status = 'OUT' and p.at > :freshAfter
             where l.token_hash = :hash""")
    Optional<Tracked> findTracked(@Param("hash") String hash, @Param("freshAfter") Instant freshAfter);

    @Query(nativeQuery = true, value = """
            select l.tenant_id as "tenantId", r.id as "riderId", r.name as "riderName", t.name as "businessName"
              from delivery_rider_link l
              join delivery_rider r on r.id = l.rider_id and r.tenant_id = l.tenant_id and r.is_active
              join tenant t on t.id = l.tenant_id
             where l.token_hash = :hash""")
    Optional<LinkedRider> findRider(@Param("hash") String hash);

    /** The rider's earlier link stops working. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into delivery_rider_link (tenant_id, rider_id, token_hash, created_at, created_by)
            values (:tenantId, :riderId, :hash, :now, :by)
            on conflict (tenant_id, rider_id) do update set token_hash = excluded.token_hash,
                created_at = excluded.created_at, created_by = excluded.created_by""")
    void putRiderLink(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId, @Param("hash") String hash,
            @Param("by") UUID by, @Param("now") Instant now);

    /** Keeps nothing when the rider has no order out. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into delivery_rider_location (tenant_id, rider_id, latitude, longitude, at)
            select r.tenant_id, r.id, :latitude, :longitude, :now from delivery_rider r where r.tenant_id = :tenantId and r.id = :riderId
               and exists (select 1 from delivery_order o where o.tenant_id = r.tenant_id and o.rider_id = r.id and o.status = 'OUT')
            on conflict (tenant_id, rider_id) do update set latitude = excluded.latitude,
                longitude = excluded.longitude, at = excluded.at""")
    void putLocation(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId, @Param("latitude") BigDecimal latitude,
            @Param("longitude") BigDecimal longitude, @Param("now") Instant now);

    @Query(nativeQuery = true, value = """
            select count(*) > 0 from delivery_rider_location
             where tenant_id = :tenantId and rider_id = :riderId and at > :freshAfter""")
    boolean isSharing(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId, @Param("freshAfter") Instant freshAfter);

    @Modifying
    @Query(nativeQuery = true, value = "delete from delivery_rider_location where tenant_id = :tenantId and rider_id = :riderId")
    void removeLocation(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId);

    /** With no other order out, where the rider is stops being anyone's business. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            delete from delivery_rider_location where tenant_id = :tenantId and rider_id = :riderId
               and not exists (select 1 from delivery_order where tenant_id = :tenantId and rider_id = :riderId and status = 'OUT')""")
    void removeLocationIfDone(@Param("tenantId") UUID tenantId, @Param("riderId") UUID riderId);
}
