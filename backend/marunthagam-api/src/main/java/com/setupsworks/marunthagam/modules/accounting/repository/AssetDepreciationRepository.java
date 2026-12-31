package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.AssetDepreciation;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AssetDepreciationRepository extends JpaRepository<AssetDepreciation, UUID> {

    List<AssetDepreciation> findByTenantId(UUID tenantId);

    List<AssetDepreciation> findByTenantIdAndAssetId(UUID tenantId, UUID assetId);
}
