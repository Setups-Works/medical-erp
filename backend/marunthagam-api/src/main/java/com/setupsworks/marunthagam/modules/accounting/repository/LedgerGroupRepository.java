package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.LedgerGroup;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerGroupRepository extends JpaRepository<LedgerGroup, UUID> {

    Optional<LedgerGroup> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from LedgerGroup g where g.tenantId = :tenantId and g.id = :id")
    Optional<LedgerGroup> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Holds the business's groups still, so two moves at once cannot put a group under itself. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from LedgerGroup g where g.tenantId = :tenantId order by g.id")
    List<LedgerGroup> lockAll(@Param("tenantId") UUID tenantId);

    List<LedgerGroup> findByTenantId(UUID tenantId);

    List<LedgerGroup> findByTenantIdOrderBySortOrderAscNameAsc(UUID tenantId);

    List<LedgerGroup> findByTenantIdAndSystemCodeIsNotNull(UUID tenantId);

    boolean existsByTenantIdAndNameIgnoreCase(UUID tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNot(UUID tenantId, String name, UUID id);
}
