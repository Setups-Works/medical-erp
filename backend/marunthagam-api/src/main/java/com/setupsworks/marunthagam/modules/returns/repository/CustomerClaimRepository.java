package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaim;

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

/** Claims from customers. Every query names the tenant; row-level security is the safety net behind it. */
public interface CustomerClaimRepository extends JpaRepository<CustomerClaim, UUID>, JpaSpecificationExecutor<CustomerClaim> {

    interface LineCount {
        UUID getId();

        long getLineCount();
    }

    /** The claim with everything its screen shows. */
    @EntityGraph(attributePaths = { "place", "party", "lines", "lines.item" })
    @Query("select c from CustomerClaim c where c.tenantId = :tenantId and c.id = :id")
    Optional<CustomerClaim> findWithLines(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @EntityGraph(attributePaths = { "place", "party", "lines", "lines.item" })
    Optional<CustomerClaim> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CustomerClaim c where c.tenantId = :tenantId and c.id = :id")
    Optional<CustomerClaim> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first claim. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = { "place", "party" })
    Page<CustomerClaim> findAll(Specification<CustomerClaim> spec, Pageable pageable);

    @Query("""
            select l.claim.id as id, count(l) as lineCount from CustomerClaimLine l
             where l.tenantId = :tenantId and l.claim.id in :ids group by l.claim.id""")
    List<LineCount> lineCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);
}
