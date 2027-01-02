package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.MrpRevision;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MrpRevisionRepository extends JpaRepository<MrpRevision, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from MrpRevision x where x.tenantId = :tenantId and x.id = :id")
    Optional<MrpRevision> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One new revision of a medicine at a time, until the transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);

    /** The revisions of a medicine still waiting for their day. */
    @Query("select r from MrpRevision r where r.tenantId = :tenantId and r.itemId = :itemId and r.status = 'SCHEDULED'")
    List<MrpRevision> findScheduled(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId);

    /** Oldest date first, so a later price wins when two fell due while the server was down. */
    @Query("""
            select r.id from MrpRevision r
             where r.tenantId = :tenantId and r.status = 'SCHEDULED' and r.effectiveFrom <= :today
             order by r.effectiveFrom, r.createdAt""")
    List<UUID> findDue(@Param("tenantId") UUID tenantId, @Param("today") LocalDate today);
}
