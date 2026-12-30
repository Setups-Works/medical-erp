package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Companies (CAT-16). Every query names the tenant; row-level security is the safety net behind it. */
public interface ManufacturerRepository
        extends JpaRepository<Manufacturer, UUID>, JpaSpecificationExecutor<Manufacturer> {

    /** How many rows point at a company. */
    interface Uses {
        UUID getCompanyId();

        long getTotal();
    }

    Optional<Manufacturer> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Manufacturer> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Manufacturer m where m.tenantId = :tenantId and m.id = :id")
    Optional<Manufacturer> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select m from Manufacturer m where m.tenantId = :tenantId and m.active = true order by lower(m.name), m.id")
    List<Manufacturer> findActive(@Param("tenantId") UUID tenantId);

    /** Companies that make at least one medicine: a filter shouldn't offer empty choices. */
    @Query("""
            select m from Manufacturer m
             where m.tenantId = :tenantId
               and exists (select 1 from Item i where i.tenantId = :tenantId and i.manufacturer.id = m.id)
             order by lower(m.name), m.id""")
    List<Manufacturer> findInUse(@Param("tenantId") UUID tenantId);

    /** The company with this name (ignoring case), active or not. */
    @Query("select m from Manufacturer m where m.tenantId = :tenantId and lower(m.name) = lower(:name)")
    Optional<Manufacturer> findByName(@Param("tenantId") UUID tenantId, @Param("name") String name);

    /** {@code exceptId}: the company being changed, or a random id when adding. */
    @Query("""
            select count(m) > 0 from Manufacturer m
             where m.tenantId = :tenantId and lower(m.name) = lower(:name) and m.id <> :exceptId""")
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("exceptId") UUID exceptId);

    @Query("select count(m) > 0 from Manufacturer m where m.tenantId = :tenantId and m.gstin = :gstin and m.id <> :exceptId")
    boolean gstinTaken(@Param("tenantId") UUID tenantId, @Param("gstin") String gstin, @Param("exceptId") UUID exceptId);

    /** True when an active brand is made or sold by this company. */
    @Query("""
            select count(b) > 0 from Brand b
             where b.tenantId = :tenantId and b.active = true and (b.manufacturerId = :id or b.marketerId = :id)""")
    boolean hasActiveBrands(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Brands each company makes or sells; a company without any is left out. */
    @Query("""
            select m.id as companyId, count(b.id) as total
              from Manufacturer m join Brand b on b.tenantId = m.tenantId and (b.manufacturerId = m.id or b.marketerId = m.id)
             where m.tenantId = :tenantId and m.id in :ids
             group by m.id""")
    List<Uses> brandCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** Medicines that name each company as manufacturer; a company without any is left out. */
    @Query("""
            select i.manufacturer.id as companyId, count(i.id) as total from Item i
             where i.tenantId = :tenantId and i.manufacturer.id in :ids
             group by i.manufacturer.id""")
    List<Uses> itemCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);
}
