package com.setupsworks.marunthagam.modules.accounting.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.TaxSection;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaxSectionRepository extends JpaRepository<TaxSection, UUID> {

    List<TaxSection> findByTenantIdOrderByKindAscCodeAscEffectiveFromDesc(UUID tenantId);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    boolean existsByTenantIdAndKindAndCodeAndEffectiveFrom(UUID tenantId, String kind, String code, LocalDate from);

    /** Whether another rate of the section starts after {@code from} and by {@code day}. */
    @Query("""
            select count(s) > 0 from TaxSection s
             where s.tenantId = :tenantId and s.kind = :kind and s.code = :code
               and s.effectiveFrom > :from and s.effectiveFrom <= :day""")
    boolean hasNewer(@Param("tenantId") UUID tenantId, @Param("kind") String kind, @Param("code") String code,
            @Param("from") LocalDate from, @Param("day") LocalDate day);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TaxSection s where s.tenantId = :tenantId and s.id = :id")
    Optional<TaxSection> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
