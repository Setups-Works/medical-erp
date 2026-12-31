package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.DebitNoteStatus;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Debit notes on suppliers. Every query names the tenant; row-level security is the safety net behind it. */
public interface PurchaseDebitNoteRepository
        extends JpaRepository<PurchaseDebitNote, UUID>, JpaSpecificationExecutor<PurchaseDebitNote> {

    @EntityGraph(attributePaths = { "place", "party", "purchaseReturn" })
    Optional<PurchaseDebitNote> findByTenantIdAndId(UUID tenantId, UUID id);

    @Override
    @EntityGraph(attributePaths = { "place", "party", "purchaseReturn" })
    Page<PurchaseDebitNote> findAll(Specification<PurchaseDebitNote> spec, Pageable pageable);

    /** Whether the return was already posted with this key. */
    boolean existsByTenantIdAndPurchaseReturnIdAndIdempotencyKey(UUID tenantId, UUID returnId, UUID key);

    /** For the supplier ledger, oldest first. */
    @EntityGraph(attributePaths = "place")
    List<PurchaseDebitNote> findByTenantIdAndPartyIdAndStatusOrderByDocDateAscIdAsc(UUID tenantId, UUID supplierId,
            DebitNoteStatus status);

    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Optional<PurchaseDebitNote> findByTenantIdAndIdAndRateDifferenceTrue(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Optional<PurchaseDebitNote> findByTenantIdAndIdempotencyKeyAndRateDifferenceTrue(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from PurchaseDebitNote n where n.tenantId = :tenantId and n.id = :id and n.rateDifference = true")
    Optional<PurchaseDebitNote> findRateNoteForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
