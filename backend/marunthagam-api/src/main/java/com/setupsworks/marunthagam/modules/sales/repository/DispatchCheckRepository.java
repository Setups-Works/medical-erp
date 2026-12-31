package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheck;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DispatchCheckRepository extends JpaRepository<DispatchCheck, UUID> {

    /** A check with the names of its challan. */
    interface CheckRow {

        UUID getId();

        UUID getChallanId();

        String getChallanNo();

        String getChallanStatus();

        String getCustomerName();

        String getStatus();

        Instant getStartedAt();

        Instant getCompletedAt();

        String getCompletedByName();

        long getVersion();
    }

    String ROWS = """
            select k.id, k.challan_id as "challanId", c.doc_no as "challanNo", c.status as "challanStatus",
                   p.name as "customerName", k.status, k.started_at as "startedAt", k.completed_at as "completedAt",
                   u.full_name as "completedByName", k.version
              from dispatch_check k
              join delivery_challan c on c.id = k.challan_id and c.tenant_id = k.tenant_id
              join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
              left join app_user u on u.id = k.completed_by
             where k.tenant_id = :tenantId and\s""";

    @Query(nativeQuery = true, value = ROWS + "k.id = :id")
    Optional<CheckRow> findRow(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query(nativeQuery = true, value = ROWS + "k.challan_id = :challanId")
    Optional<CheckRow> findRowOfChallan(@Param("tenantId") UUID tenantId, @Param("challanId") UUID challanId);

    /** Newest first. */
    @Query(nativeQuery = true, value = ROWS + "k.status in (:states) order by k.started_at desc, k.id desc limit :size")
    List<CheckRow> findRows(@Param("tenantId") UUID tenantId, @Param("states") Collection<String> states, @Param("size") int size);

    /** Holds the check, so that a scan and the completion can't pass each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select k from DispatchCheck k where k.tenantId = :tenantId and k.id = :id")
    Optional<DispatchCheck> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
