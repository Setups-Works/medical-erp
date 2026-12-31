package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;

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

/** Credit notes to customers. Every query names the tenant; row-level security is the safety net behind it. */
public interface SalesCreditNoteRepository
        extends JpaRepository<SalesCreditNote, UUID>, JpaSpecificationExecutor<SalesCreditNote> {

    /** The note with everything its screen shows. */
    @EntityGraph(attributePaths = { "place", "party", "salesReturn", "bill" })
    Optional<SalesCreditNote> findByTenantIdAndId(UUID tenantId, UUID id);

    @Override
    @EntityGraph(attributePaths = { "place", "party", "salesReturn", "bill" })
    Page<SalesCreditNote> findAll(Specification<SalesCreditNote> spec, Pageable pageable);

    /** Holds the note's row, so two people printing at once never share a copy number. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from SalesCreditNote n where n.tenantId = :tenantId and n.id = :id")
    Optional<SalesCreditNote> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Optional<SalesCreditNote> findByTenantIdAndIdAndRateDifferenceTrue(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Optional<SalesCreditNote> findByTenantIdAndIdempotencyKeyAndRateDifferenceTrue(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from SalesCreditNote n where n.tenantId = :tenantId and n.id = :id and n.rateDifference = true")
    Optional<SalesCreditNote> findRateNoteForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The credit note of an exchanged return, whose value waits for the customer's next bill. */
    @Query("""
            select n.id from SalesCreditNote n
             where n.tenantId = :tenantId and n.salesReturn.id = :returnId and n.settleMode = 'EXCHANGE'
               and n.status = 'POSTED'""")
    Optional<UUID> findExchange(@Param("tenantId") UUID tenantId, @Param("returnId") UUID returnId);

    @Query("select n.docNo from SalesCreditNote n where n.tenantId = :tenantId and n.salesReturn.id = :returnId")
    Optional<String> findNumber(@Param("tenantId") UUID tenantId, @Param("returnId") UUID returnId);

    boolean existsByTenantIdAndSalesReturnIdAndIdempotencyKey(UUID tenantId, UUID returnId, UUID key);

    boolean existsByTenantIdAndPlaceIdAndFyIdAndDocNo(UUID tenantId, UUID branchId, UUID fyId, String docNo);
}
