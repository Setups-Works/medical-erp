package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.Indent;
import com.setupsworks.marunthagam.modules.purchase.domain.IndentStatus;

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

/** Indents. Every query names the tenant; row-level security is the safety net behind it. */
public interface IndentRepository extends JpaRepository<Indent, UUID>, JpaSpecificationExecutor<Indent> {

    interface OutletCount {

        UUID getBranchId();

        String getBranchName();

        IndentStatus getStatus();

        long getIndents();
    }

    @EntityGraph(attributePaths = "branch")
    Optional<Indent> findByTenantIdAndId(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = "branch")
    Optional<Indent> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Indent i where i.tenantId = :tenantId and i.id = :id")
    Optional<Indent> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first indent. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = "branch")
    Page<Indent> findAll(Specification<Indent> spec, Pageable pageable);

    @Query("""
            select b.id as branchId, b.name as branchName, i.status as status, count(i) as indents
              from Indent i join i.branch b where i.tenantId = :tenantId
             group by b.id, b.name, i.status order by b.name, i.status""")
    List<OutletCount> countByOutlet(@Param("tenantId") UUID tenantId);
}
