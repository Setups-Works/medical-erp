package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Bundle;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bundles (CAT-26). Every query names the tenant; row-level security is the safety net behind it. */
public interface BundleRepository extends JpaRepository<Bundle, UUID>, JpaSpecificationExecutor<Bundle> {

    Optional<Bundle> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Bundle> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bundle b where b.tenantId = :tenantId and b.id = :id")
    Optional<Bundle> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Active bundles with this medicine in them, by name. */
    @Query("""
            select b from Bundle b join b.lines l
             where b.tenantId = :tenantId and b.active = true and l.item.id = :itemId
             order by lower(b.name), b.id""")
    List<Bundle> findActiveWithItem(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId);

    /** {@code exceptId}: the bundle being changed, or a random id when adding (the same below). */
    @Query("select count(b) > 0 from Bundle b where b.tenantId = :tenantId and b.nameKey = lower(:name) and b.id <> :exceptId")
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("exceptId") UUID exceptId);

    @Query("select count(b) > 0 from Bundle b where b.tenantId = :tenantId and lower(b.code) = lower(:code) and b.id <> :exceptId")
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("code") String code, @Param("exceptId") UUID exceptId);

    @Query("select count(b) > 0 from Bundle b where b.tenantId = :tenantId and lower(b.barcode) = lower(:barcode) and b.id <> :exceptId")
    boolean barcodeTaken(@Param("tenantId") UUID tenantId, @Param("barcode") String barcode,
            @Param("exceptId") UUID exceptId);
}
