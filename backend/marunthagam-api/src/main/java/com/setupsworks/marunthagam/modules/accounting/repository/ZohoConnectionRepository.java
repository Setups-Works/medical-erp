package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.ZohoConnection;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ZohoConnectionRepository extends JpaRepository<ZohoConnection, UUID> {

    Optional<ZohoConnection> findByTenantId(UUID tenantId);
}
