package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.CustomerHealth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Sealed health profiles. Every query names the tenant; row-level security is the safety net behind it. */
public interface CustomerHealthRepository extends JpaRepository<CustomerHealth, UUID> {

    Optional<CustomerHealth> findByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    long countByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    /** Who has a profile, never what is in it. */
    @Query("select h.partyId from CustomerHealth h where h.tenantId = :tenantId")
    Set<UUID> withProfile(@Param("tenantId") UUID tenantId);

    /** One change at a time per customer until the transaction ends, also when nothing is recorded yet. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);
}
