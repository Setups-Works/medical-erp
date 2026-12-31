package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.ChequeFormat;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChequeFormatRepository extends JpaRepository<ChequeFormat, UUID> {

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    boolean existsByTenantId(UUID tenantId);

    boolean existsByTenantIdAndNameIgnoreCase(UUID tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNot(UUID tenantId, String name, UUID id);

    Optional<ChequeFormat> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from ChequeFormat f where f.tenantId = :tenantId and f.id = :id")
    Optional<ChequeFormat> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select f from ChequeFormat f where f.tenantId = :tenantId order by lower(f.name)")
    List<ChequeFormat> findAllByName(@Param("tenantId") UUID tenantId);
}
