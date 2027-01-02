package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckScan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The scans of check-ins. */
public interface GrnCheckScanRepository extends JpaRepository<GrnCheckScan, UUID> {

    @Query("""
            select s from GrnCheckScan s join fetch s.item join fetch s.rack
             where s.tenantId = :tenantId and s.checkId = :checkId order by s.scannedAt, s.id""")
    List<GrnCheckScan> findScans(@Param("tenantId") UUID tenantId, @Param("checkId") UUID checkId);

    Optional<GrnCheckScan> findByTenantIdAndCheckIdAndId(UUID tenantId, UUID checkId, UUID id);
}
