package com.setupsworks.marunthagam.modules.pricing.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.PriceListItem;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Rates on price lists (PRC-02). Every query names the tenant. */
public interface PriceListItemRepository extends JpaRepository<PriceListItem, PriceListItem.Key> {

    /** How many medicines have a rate on a list. */
    interface ListSize {
        UUID getListId();

        long getItems();
    }

    /** A rate with its medicine, whose row belongs to catalog. */
    interface RateLine {
        UUID getItem();

        String getCode();

        String getName();

        BigDecimal getRate();
    }

    /** Lists without any rate are left out. */
    @Query("""
            select i.priceListId as listId, count(i.itemId) as items from PriceListItem i
             where i.tenantId = :tenantId group by i.priceListId""")
    List<ListSize> sizes(@Param("tenantId") UUID tenantId);

    long countByTenantIdAndPriceListId(UUID tenantId, UUID priceListId);

    Optional<PriceListItem> findByTenantIdAndPriceListIdAndItemId(UUID tenantId, UUID priceListId, UUID itemId);

    /** The rate, when the list is switched on. */
    @Query("""
            select i.rate from PriceListItem i join PriceList l on l.id = i.priceListId and l.tenantId = i.tenantId
             where i.tenantId = :tenantId and i.priceListId = :listId and i.itemId = :itemId and l.active = true""")
    Optional<BigDecimal> findActiveRate(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId,
            @Param("itemId") UUID itemId);

    /** {@code pattern}: a {@code SearchText} pattern over names and codes; {@code %} for all. */
    @Query(nativeQuery = true, value = """
            select count(*) from price_list_item p join item i on i.tenant_id = p.tenant_id and i.id = p.item_id
             where p.tenant_id = :tenantId and p.price_list_id = :listId
               and (lower(i.name) like :pattern escape '!' or lower(coalesce(i.code, '')) like :pattern escape '!')""")
    long countLines(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId, @Param("pattern") String pattern);

    /** By medicine name; ties by id, so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select p.item_id as item, i.code, i.name, p.rate
              from price_list_item p join item i on i.tenant_id = p.tenant_id and i.id = p.item_id
             where p.tenant_id = :tenantId and p.price_list_id = :listId
               and (lower(i.name) like :pattern escape '!' or lower(coalesce(i.code, '')) like :pattern escape '!')
             order by lower(i.name), p.item_id
            offset :offset limit :size""")
    List<RateLine> findLines(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId,
            @Param("pattern") String pattern, @Param("offset") long offset, @Param("size") int size);
}
