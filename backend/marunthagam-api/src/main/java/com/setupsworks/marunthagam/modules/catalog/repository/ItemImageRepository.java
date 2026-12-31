package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemImage;

import org.springframework.data.jpa.repository.JpaRepository;

/** Photos of medicines (CAT-13). Every query names the tenant; row-level security is the safety net behind it. */
public interface ItemImageRepository extends JpaRepository<ItemImage, UUID> {

    List<ItemImage> findByTenantIdAndItemIdOrderByPlace(UUID tenantId, UUID itemId);

    Optional<ItemImage> findByTenantIdAndItemIdAndId(UUID tenantId, UUID itemId, UUID id);
}
