package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategory;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BatchCategoryRepository extends JpaRepository<BatchCategory, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from BatchCategory x where x.tenantId = :tenantId and x.id = :id")
    Optional<BatchCategory> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Optional<BatchCategory> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<BatchCategory> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    boolean existsByTenantIdAndCode(UUID tenantId, String code);

    /** One change of a tenant's categories at a time, until the transaction ends: the codes and names checked stay free. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);
}
