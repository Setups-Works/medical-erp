package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.StorageCondition;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Storage conditions (CAT-06). Every query names the tenant; row-level security is the safety net behind it. */
public interface StorageConditionRepository extends JpaRepository<StorageCondition, UUID> {

    Optional<StorageCondition> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StorageCondition s where s.tenantId = :tenantId and s.id = :id")
    Optional<StorageCondition> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select s from StorageCondition s where s.tenantId = :tenantId order by lower(s.name), s.id")
    List<StorageCondition> findAllByName(@Param("tenantId") UUID tenantId);

    @Query("""
            select s from StorageCondition s where s.tenantId = :tenantId and s.active = :active
             order by lower(s.name), s.id""")
    List<StorageCondition> findByStatus(@Param("tenantId") UUID tenantId, @Param("active") boolean active);

    /** {@code exceptId}: the condition being changed, or a random id when adding. */
    @Query("""
            select count(s) > 0 from StorageCondition s
             where s.tenantId = :tenantId and lower(s.name) = lower(:name) and s.id <> :exceptId""")
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("exceptId") UUID exceptId);
}
