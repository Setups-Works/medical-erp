package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.TenantRows;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TenantSettingRepository extends JpaRepository<TenantRows.TenantSetting, TenantRows.TenantKey> {
    List<TenantRows.TenantSetting> findByTenantId(UUID tenantId);

    /**
     * The settings version of a tenant: every stored row counts {@code version + 1}, so creating a row and changing
     * one both raise the total, and nothing ever lowers it (rows are never deleted). 0 = nothing stored yet.
     */
    @Query("select coalesce(sum(s.version + 1), 0) from com.setupsworks.marunthagam.modules.tenancy.domain.TenantRows$TenantSetting s where s.tenantId = :tenantId")
    long settingsVersion(UUID tenantId);
}
