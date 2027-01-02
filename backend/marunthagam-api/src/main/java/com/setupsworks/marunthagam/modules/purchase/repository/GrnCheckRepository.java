package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheck;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Check-ins of goods received notes. */
public interface GrnCheckRepository extends JpaRepository<GrnCheck, UUID> {

    Optional<GrnCheck> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<GrnCheck> findByTenantIdAndReceiptId(UUID tenantId, UUID receiptId);

    boolean existsByTenantIdAndReceiptIdAndStatus(UUID tenantId, UUID receiptId, GrnCheckStatus status);

    /** Locks the row until the transaction ends: several people scan into one check at the same time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from GrnCheck c where c.tenantId = :tenantId and c.id = :id")
    Optional<GrnCheck> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Newest first. */
    @Query("""
            select c from GrnCheck c join fetch c.receipt r join fetch r.supplier
             where c.tenantId = :tenantId and c.status in :statuses order by c.startedAt desc, c.id desc""")
    List<GrnCheck> findNewest(@Param("tenantId") UUID tenantId, @Param("statuses") Collection<GrnCheckStatus> statuses,
            Limit limit);
}
