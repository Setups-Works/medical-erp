package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Salt;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Salts (CAT-15). Every query names the tenant; row-level security is the safety net behind it. */
public interface SaltRepository extends JpaRepository<Salt, UUID>, JpaSpecificationExecutor<Salt> {

    /** The ones among {@code ids} that are the tenant's own. */
    List<Salt> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Salt s where s.tenantId = :tenantId and s.id = :id")
    Optional<Salt> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The salt with this tidied name, ignoring case and spacing, active or not. */
    @Query("select s from Salt s where s.tenantId = :tenantId and s.nameKey = lower(:name)")
    Optional<Salt> findByName(@Param("tenantId") UUID tenantId, @Param("name") String name);

    /** {@code exceptId}: the salt being changed, or a random id when adding. */
    @Query("select count(s) > 0 from Salt s where s.tenantId = :tenantId and s.nameKey = lower(:name) and s.id <> :exceptId")
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("exceptId") UUID exceptId);
}
