package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.FleetRecord;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

/** What riders, vehicles, shifts and delivery areas are all read by. */
@NoRepositoryBean
public interface FleetRecordRepository<T extends FleetRecord> extends JpaRepository<T, UUID> {

    Optional<T> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Those in use first, then by name. */
    @Query("""
            select x from #{#entityName} x where x.tenantId = :tenantId and x.branchId = :branchId
             order by x.active desc, lower(x.name)""")
    List<T> findByBranch(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    boolean existsByTenantIdAndBranchIdAndId(UUID tenantId, UUID branchId, UUID id);
}
