package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.FixedAsset;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FixedAssetRepository extends JpaRepository<FixedAsset, UUID> {

    List<FixedAsset> findByTenantIdOrderByPurchaseDateDescNameAsc(UUID tenantId);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from FixedAsset a where a.tenantId = :tenantId and a.id = :id")
    Optional<FixedAsset> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
