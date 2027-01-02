package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** Medicines as purchase shows them, read only. */
public interface PurchaseItemRepository extends Repository<PurchaseItem, UUID> {

    Optional<PurchaseItem> findByTenantIdAndId(UUID tenantId, UUID id);

    List<PurchaseItem> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** What entering a bill needs to know of a medicine. */
    interface EntryFacts {

        UUID getId();

        String getName();

        boolean getActive();

        String getHsn();

        UUID getTaxRateId();

        UUID getPackUnitId();

        UUID getLooseUnitId();
    }

    interface FreeQtyScheme {

        UUID getItemId();

        BigDecimal getBuyQty();

        BigDecimal getFreeQty();
    }

    @Query(nativeQuery = true, value = """
            select i.id as "id", i.name as "name", i.is_active as "active", i.hsn_code as "hsn",
                   i.tax_rate_id as "taxRateId", i.pack_unit_id as "packUnitId", i.loose_unit_id as "looseUnitId"
              from item i where i.tenant_id = :tenantId and i.id in (:ids)""")
    List<EntryFacts> findEntryFacts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** The purchase free-quantity scheme in force on {@code on} for each medicine that has one (PRC-04). */
    @Query(nativeQuery = true, value = """
            select s.item_id as "itemId", s.buy_qty as "buyQty", s.free_qty as "freeQty" from free_qty_scheme s
             where s.tenant_id = :tenantId and s.item_id in (:ids) and s.active
               and s.applies_to in ('PURCHASE', 'BOTH')
               and s.valid_from <= :on and (s.valid_to is null or s.valid_to >= :on)""")
    List<FreeQtyScheme> findFreeQtySchemes(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids,
            @Param("on") LocalDate on);

    /** Those of these medicines that can still be ordered: active and not discontinued. */
    @Query(nativeQuery = true, value = """
            select i.* from item i
             where i.tenant_id = :tenantId and i.id in (:ids) and i.is_active and i.discontinued_at is null""")
    List<PurchaseItem> findOrderable(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query(nativeQuery = true, value = "select i.* from item i where i.tenant_id = :tenantId and i.id = :id and i.is_active")
    Optional<PurchaseItem> findActive(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Found by one of its barcodes, or by its own code (a scanner may read either). */
    @Query(nativeQuery = true, value = """
            select i.id from item i
             where i.tenant_id = :tenantId
               and (i.code = :code or exists (select 1 from barcode b where b.tenant_id = i.tenant_id
                                                and b.item_id = i.id and b.code = :code))
             limit 1""")
    Optional<UUID> findIdByCode(@Param("tenantId") UUID tenantId, @Param("code") String code);
}
