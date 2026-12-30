package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Companies, read side only: {@code ManufacturerStore} still writes them. */
public interface ManufacturerRepository extends Repository<Manufacturer, UUID> {

    Optional<Manufacturer> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Manufacturer> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    @Query("select m from Manufacturer m where m.tenantId = :tenantId and m.active = true order by lower(m.name), m.id")
    List<Manufacturer> findActive(@Param("tenantId") UUID tenantId);
}
