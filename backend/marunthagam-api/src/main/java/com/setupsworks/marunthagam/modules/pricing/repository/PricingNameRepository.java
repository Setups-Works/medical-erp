package com.setupsworks.marunthagam.modules.pricing.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.pricing.domain.PriceList;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Names of medicines, categories, manufacturers and customers for the pricing screens, many at once. Their rows belong to
 * catalog and party, so these are read-only queries without an entity. Every query names the tenant.
 */
public interface PricingNameRepository extends Repository<PriceList, UUID> {

    interface ItemLabel {
        UUID getId();

        String getCode();

        String getName();
    }

    interface Label {
        UUID getId();

        String getName();
    }

    /** What a medicine belongs to; the category's parent too. */
    interface Belonging {
        UUID getId();

        UUID getCategory();

        UUID getParent();

        UUID getManufacturer();
    }

    @Query(nativeQuery = true, value = "select id, code, name from item where tenant_id = :tenantId and id in (:ids)")
    List<ItemLabel> itemLabels(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query(nativeQuery = true,
            value = "select id, name from manufacturer where tenant_id = :tenantId and id in (:ids)")
    List<Label> manufacturerLabels(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query(nativeQuery = true,
            value = "select id, name from item_category where tenant_id = :tenantId and id in (:ids)")
    List<Label> categoryLabels(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query(nativeQuery = true, value = "select id, name from party where tenant_id = :tenantId and id in (:ids)")
    List<Label> partyLabels(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** The active medicine categories, "Parent / Child". */
    @Query(nativeQuery = true, value = """
            select c.id, case when p.id is null then c.name else p.name || ' / ' || c.name end as name
              from item_category c left join item_category p on p.id = c.parent_id and p.tenant_id = c.tenant_id
             where c.tenant_id = :tenantId and c.kind = 'CATEGORY' and c.is_active
             order by lower(coalesce(p.name, c.name)), p.id nulls first, lower(c.name)""")
    List<Label> activeCategories(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select i.id, i.category_id as category, c.parent_id as parent, i.manufacturer_id as manufacturer
              from item i left join item_category c on c.id = i.category_id and c.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.id in (:ids)""")
    List<Belonging> belongings(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    default Map<UUID, ItemLabel> items(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of()
                : itemLabels(tenantId, ids).stream().collect(Collectors.toMap(ItemLabel::getId, l -> l));
    }

    default Map<UUID, String> manufacturers(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : byId(manufacturerLabels(tenantId, ids));
    }

    default Map<UUID, String> categories(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : byId(categoryLabels(tenantId, ids));
    }

    default Map<UUID, String> parties(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : byId(partyLabels(tenantId, ids));
    }

    private static Map<UUID, String> byId(List<Label> labels) {
        return labels.stream().collect(Collectors.toMap(Label::getId, Label::getName));
    }
}
