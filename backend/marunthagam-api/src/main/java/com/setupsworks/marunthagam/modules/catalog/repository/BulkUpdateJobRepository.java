package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.BulkStatus;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkUpdateJob;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

/** Bulk update jobs. Every query names the tenant; row-level security is the safety net behind it. */
public interface BulkUpdateJobRepository extends JpaRepository<BulkUpdateJob, UUID> {

    Optional<BulkUpdateJob> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from BulkUpdateJob j where j.tenantId = :tenantId and j.id = :id")
    Optional<BulkUpdateJob> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Newest first; ties by id (time-ordered), so pages never overlap. */
    @Query("select j from BulkUpdateJob j where j.tenantId = :tenantId order by j.createdAt desc, j.id desc")
    Page<BulkUpdateJob> findNewest(@Param("tenantId") UUID tenantId, Pageable page);

    @Query("""
            select j from BulkUpdateJob j where j.tenantId = :tenantId and j.status = :status
             order by j.createdAt desc, j.id desc""")
    Page<BulkUpdateJob> findNewest(@Param("tenantId") UUID tenantId, @Param("status") BulkStatus status, Pageable page);

    /**
     * Makes two people who start a job at once take turns until the transaction ends, so {@link #lastNumber} plus one is
     * never used twice.
     */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockNumbers(@Param("key") String key);

    @Query("select coalesce(max(j.jobNumber), 0) from BulkUpdateJob j where j.tenantId = :tenantId")
    long lastNumber(@Param("tenantId") UUID tenantId);
}
