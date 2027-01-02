package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.InboxBillStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInboxBill;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bills received by email. */
public interface PurchaseInboxBillRepository extends JpaRepository<PurchaseInboxBill, UUID> {

    Optional<PurchaseInboxBill> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from PurchaseInboxBill b where b.tenantId = :tenantId and b.id = :id")
    Optional<PurchaseInboxBill> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Page<PurchaseInboxBill> findByTenantId(UUID tenantId, Pageable page);

    Page<PurchaseInboxBill> findByTenantIdAndStatus(UUID tenantId, InboxBillStatus status, Pageable page);

    long countByTenantIdAndStatus(UUID tenantId, InboxBillStatus status);

    boolean existsByTenantIdAndMailKeyAndPartNo(UUID tenantId, String mailKey, int partNo);

    /** One transaction at a time per key, until it ends: the same email delivered twice at once is kept once. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);
}
