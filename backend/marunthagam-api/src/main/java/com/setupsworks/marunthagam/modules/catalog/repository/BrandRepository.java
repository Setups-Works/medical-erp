package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Brand;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Brands (CAT-16). Every query names the tenant; row-level security is the safety net behind it. */
public interface BrandRepository extends JpaRepository<Brand, UUID>, JpaSpecificationExecutor<Brand> {

    /** How many medicines carry the brand's name as their brand text. */
    interface ItemCount {
        UUID getBrandId();

        long getItems();
    }

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Brand b where b.tenantId = :tenantId and b.id = :id")
    Optional<Brand> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** {@code exceptId}: the brand being changed, or a random id when adding. */
    @Query("select count(b) > 0 from Brand b where b.tenantId = :tenantId and b.nameKey = lower(:name) and b.id <> :exceptId")
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("exceptId") UUID exceptId);

    /** Brands without any medicine are left out. */
    @Query("""
            select b.id as brandId, count(i.id) as items
              from Brand b join Item i on i.tenantId = b.tenantId and i.brandKey = b.nameKey
             where b.tenantId = :tenantId and b.id in :ids
             group by b.id""")
    List<ItemCount> itemCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);
}
