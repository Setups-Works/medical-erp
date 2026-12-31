package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.NarrationTemplate;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NarrationTemplateRepository extends JpaRepository<NarrationTemplate, UUID> {

    @Query("select t from NarrationTemplate t where t.tenantId = :tenantId order by lower(t.name)")
    List<NarrationTemplate> findAllByName(@Param("tenantId") UUID tenantId);

    Optional<NarrationTemplate> findByTenantIdAndNameIgnoreCase(UUID tenantId, String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from NarrationTemplate t where t.tenantId = :tenantId and t.id = :id")
    Optional<NarrationTemplate> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
