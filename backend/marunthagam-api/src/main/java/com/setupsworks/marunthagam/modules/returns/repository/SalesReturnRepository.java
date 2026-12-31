package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;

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

/** Sales returns. Every query names the tenant; row-level security is the safety net behind it. */
public interface SalesReturnRepository extends JpaRepository<SalesReturn, UUID>, JpaSpecificationExecutor<SalesReturn> {

    /** The return with everything its screen shows but its lines. */
    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Optional<SalesReturn> findByTenantIdAndId(UUID tenantId, UUID id);

    @Override
    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Page<SalesReturn> findAll(Specification<SalesReturn> spec, Pageable pageable);

    Optional<SalesReturn> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Holds the return's row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from SalesReturn r where r.tenantId = :tenantId and r.id = :id")
    Optional<SalesReturn> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first return. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);
}
