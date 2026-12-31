package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.ServiceItem;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServiceItemRepository extends JpaRepository<ServiceItem, UUID> {

    /** By name; the ones switched off only when asked for. */
    @Query("""
            select s from ServiceItem s where s.tenantId = :tenantId and (s.active = true or :activeOnly = false)
             order by lower(s.name), s.id""")
    List<ServiceItem> findByName(@Param("tenantId") UUID tenantId, @Param("activeOnly") boolean activeOnly);

    List<ServiceItem> findByTenantIdAndActiveTrueAndIdIn(UUID tenantId, Collection<UUID> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ServiceItem s where s.tenantId = :tenantId and s.id = :id")
    Optional<ServiceItem> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
