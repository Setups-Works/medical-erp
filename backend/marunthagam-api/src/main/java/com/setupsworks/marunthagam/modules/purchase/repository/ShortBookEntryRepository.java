package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookEntry;
import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The short book. */
public interface ShortBookEntryRepository extends JpaRepository<ShortBookEntry, UUID> {

    /** Newest first. */
    @EntityGraph(attributePaths = "item")
    @Query("""
            select e from ShortBookEntry e
             where e.tenantId = :tenantId and e.branchId = :branchId and e.status = :status
             order by e.createdAt desc, e.id""")
    List<ShortBookEntry> findNewest(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("status") ShortBookStatus status, Limit limit);

    /** Locks the row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ShortBookEntry e where e.tenantId = :tenantId and e.id = :id")
    Optional<ShortBookEntry> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    boolean existsByTenantIdAndBranchIdAndItemIdAndStatus(UUID tenantId, UUID branchId, UUID itemId,
            ShortBookStatus status);

    /** One transaction at a time per key, until it ends: two people can't add the same medicine at once. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);
}
