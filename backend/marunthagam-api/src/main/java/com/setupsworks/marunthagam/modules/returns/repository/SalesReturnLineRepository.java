package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;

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

/** The lines of sales returns. Every query names the tenant; row-level security is the safety net behind it. */
public interface SalesReturnLineRepository
        extends JpaRepository<SalesReturnLine, UUID>, JpaSpecificationExecutor<SalesReturnLine> {

    /** The line with everything the inspection screen shows. */
    @EntityGraph(attributePaths = { "batch", "salesReturn", "salesReturn.place", "salesReturn.party", "salesReturn.bill" })
    Optional<SalesReturnLine> findByTenantIdAndId(UUID tenantId, UUID id);

    @Override
    @EntityGraph(attributePaths = { "batch", "salesReturn", "salesReturn.place", "salesReturn.party", "salesReturn.bill" })
    Page<SalesReturnLine> findAll(Specification<SalesReturnLine> spec, Pageable pageable);

    /** Locks the line, not the return: two people saving the same line queue up, and the version tells the second one. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SalesReturnLine l where l.tenantId = :tenantId and l.id = :id")
    Optional<SalesReturnLine> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    List<SalesReturnLine> findByTenantIdAndSalesReturnIdOrderByLineNo(UUID tenantId, UUID returnId);
}
