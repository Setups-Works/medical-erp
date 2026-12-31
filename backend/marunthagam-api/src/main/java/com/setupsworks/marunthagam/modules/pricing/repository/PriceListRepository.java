package com.setupsworks.marunthagam.modules.pricing.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.PriceList;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Price lists (PRC-02). Every query names the tenant; row-level security is the safety net behind it. */
public interface PriceListRepository extends JpaRepository<PriceList, UUID> {

    /** Active first, then by name. */
    @Query("select l from PriceList l where l.tenantId = :tenantId order by l.active desc, lower(l.name), l.id")
    List<PriceList> findInOrder(@Param("tenantId") UUID tenantId);

    Optional<PriceList> findByTenantIdAndId(UUID tenantId, UUID id);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from PriceList x where x.tenantId = :tenantId and x.id = :id")
    Optional<PriceList> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
