package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.DebitNoteStatus;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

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
}
