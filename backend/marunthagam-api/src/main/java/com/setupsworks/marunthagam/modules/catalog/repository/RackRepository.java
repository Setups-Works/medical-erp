package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Rack;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Racks (CAT-07). Every query names the tenant; row-level security is the safety net behind it. */
public interface RackRepository extends JpaRepository<Rack, UUID>, JpaSpecificationExecutor<Rack> {

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Rack r where r.tenantId = :tenantId and r.id = :id")
    Optional<Rack> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Codes are stored upper-case. {@code exceptId}: the rack being changed, or a random id when adding. */
    @Query("""
            select count(r) > 0 from Rack r
             where r.tenantId = :tenantId and r.branchId = :branchId and r.code = :code and r.id <> :exceptId""")
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("code") String code,
            @Param("exceptId") UUID exceptId);

    /** The racks one medicine is kept on, one per branch at most. */
    @Query("""
            select r from Rack r, ItemRack k
             where k.tenantId = :tenantId and k.itemId = :itemId and r.id = k.rackId and r.tenantId = k.tenantId""")
    List<Rack> findByItem(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId);

    long countByTenantIdAndBranchId(UUID tenantId, UUID branchId);

    List<Rack> findByTenantIdAndBranchIdOrderByCode(UUID tenantId, UUID branchId);
}
