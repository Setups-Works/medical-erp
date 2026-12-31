package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryTrip;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryTripRepository extends JpaRepository<DeliveryTrip, UUID> {

    /** {@code tripId}: null for a challan that is on no trip. */
    interface TripChallan {

        UUID getTripId();

        UUID getId();

        String getDocNo();

        String getCustomerName();
    }

    interface PickLine {

        UUID getTripId();

        String getItemName();

        BigDecimal getQty();

        String getRack();
    }

    @EntityGraph(attributePaths = "route")
    @Query("select t from DeliveryTrip t where t.tenantId = :tenantId order by t.date desc, t.createdAt desc")
    List<DeliveryTrip> findLatest(@Param("tenantId") UUID tenantId, Pageable at);

    @Query(nativeQuery = true, value = """
            select l.trip_id as "tripId", c.id, c.doc_no as "docNo", p.name as "customerName" from delivery_trip_challan l
              join delivery_challan c on c.id = l.challan_id and c.tenant_id = l.tenant_id
              join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
             where l.tenant_id = :tenantId and l.trip_id in (:tripIds) order by c.doc_no""")
    List<TripChallan> findChallans(@Param("tenantId") UUID tenantId, @Param("tripIds") Collection<UUID> tripIds);

    /** What to take from the shelves for each trip, rack by rack. */
    @Query(nativeQuery = true, value = """
            select l.trip_id as "tripId", i.name as "itemName", sum(d.qty + d.free_qty) as qty,
                   string_agg(distinct r.code, ', ') as rack
              from delivery_trip_challan l
              join delivery_challan c on c.id = l.challan_id and c.tenant_id = l.tenant_id
              join delivery_challan_line d on d.challan_id = l.challan_id and d.tenant_id = l.tenant_id
              join item i on i.id = d.item_id and i.tenant_id = d.tenant_id
              left join item_rack k on k.item_id = d.item_id and k.branch_id = c.branch_id and k.tenant_id = d.tenant_id
              left join rack r on r.id = k.rack_id and r.tenant_id = k.tenant_id
             where l.tenant_id = :tenantId and l.trip_id in (:tripIds)
             group by l.trip_id, i.id, i.name order by rack nulls last, lower(i.name)""")
    List<PickLine> findPickLines(@Param("tenantId") UUID tenantId, @Param("tripIds") Collection<UUID> tripIds);

    @Query(nativeQuery = true, value = """
            select cast(null as uuid) as "tripId", c.id, c.doc_no as "docNo", p.name as "customerName"
              from delivery_challan c join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
             where c.tenant_id = :tenantId and c.status = 'PACKED'
               and not exists (select 1 from delivery_trip_challan l where l.tenant_id = c.tenant_id and l.challan_id = c.id)
             order by c.doc_date, c.doc_no limit 200""")
    List<TripChallan> findWaiting(@Param("tenantId") UUID tenantId);

    /** Lets one request at a time make the trip with this id, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from DeliveryTrip t where t.tenantId = :tenantId and t.id = :id")
    Optional<DeliveryTrip> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** 0 when the challan is not packed (any more) or is on another trip. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into delivery_trip_challan (tenant_id, trip_id, challan_id, created_by, updated_by)
            select c.tenant_id, :tripId, c.id, :by, :by from delivery_challan c
             where c.tenant_id = :tenantId and c.id = :challanId and c.status = 'PACKED'
            on conflict (tenant_id, challan_id) do nothing""")
    int putChallan(@Param("tenantId") UUID tenantId, @Param("tripId") UUID tripId, @Param("challanId") UUID challanId,
            @Param("by") UUID by);

    @Modifying
    @Query(nativeQuery = true, value = "delete from delivery_trip_challan where tenant_id = :tenantId and trip_id = :tripId")
    void freeChallans(@Param("tenantId") UUID tenantId, @Param("tripId") UUID tripId);
}
