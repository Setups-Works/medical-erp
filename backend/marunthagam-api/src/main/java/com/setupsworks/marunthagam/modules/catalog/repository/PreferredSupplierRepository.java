package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.PreferredSupplier;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Medicines' preferred suppliers (CAT-27). Every query names the tenant; row-level security is the safety net. */
public interface PreferredSupplierRepository extends JpaRepository<PreferredSupplier, PreferredSupplier.Key> {

    @Query("""
            select s.supplierId from PreferredSupplier s
             where s.tenantId = :tenantId and s.itemId = :itemId order by s.place""")
    List<UUID> findSupplierIds(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId);

    long countByTenantIdAndSupplierId(UUID tenantId, UUID supplierId);

    /** A medicine that already lists the survivor keeps its list as it is; the merged supplier's entry stays put. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            update PreferredSupplier s set s.supplierId = :keepId
             where s.tenantId = :tenantId and s.supplierId = :mergedId
               and not exists (select 1 from PreferredSupplier k
                                where k.tenantId = :tenantId and k.itemId = s.itemId and k.supplierId = :keepId)""")
    @org.springframework.transaction.annotation.Transactional
    int repoint(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);
}
