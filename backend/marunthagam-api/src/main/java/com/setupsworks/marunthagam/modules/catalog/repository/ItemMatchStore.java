package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Lookups behind {@code ItemMatching}: barcodes, and name + pack + manufacturer. */
@Repository
public class ItemMatchStore {

    private final NamedParameterJdbcTemplate jdbc;

    ItemMatchStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UUID> byBarcode(UUID tenantId, Collection<String> codes) {
        if (codes.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("""
                select distinct b.item_id from barcode b
                  join item i on i.tenant_id = b.tenant_id and i.id = b.item_id and i.is_active
                 where b.tenant_id = :t and lower(b.code) in (:codes)""", new MapSqlParameterSource("t", tenantId)
                .addValue("codes", codes.stream().map(c -> c.toLowerCase(Locale.ROOT)).toList()), UUID.class);
    }

    /** A missing manufacturer on either side doesn't rule a medicine out; a different one does. */
    public List<UUID> byName(UUID tenantId, String name, String packLabel, String manufacturer) {
        return jdbc.queryForList("""
                select i.id from item i
                  left join manufacturer m on m.tenant_id = i.tenant_id and m.id = i.manufacturer_id
                 where i.tenant_id = :t and i.is_active and lower(i.name) = lower(:name)
                   and lower(coalesce(i.pack_label, '')) = lower(coalesce(cast(:pack as varchar), ''))
                   and (m.name is null or cast(:maker as varchar) is null or lower(m.name) = lower(:maker))
                 limit 2""", new MapSqlParameterSource("t", tenantId).addValue("name", name)
                .addValue("pack", packLabel).addValue("maker", manufacturer), UUID.class);
    }

    public Map<UUID, List<String>> barcodes(UUID tenantId, Collection<UUID> itemIds) {
        Map<UUID, List<String>> out = new HashMap<>();
        if (!itemIds.isEmpty()) {
            jdbc.query("""
                    select item_id, code from barcode
                     where tenant_id = :t and item_id in (:ids) and kind <> 'INTERNAL' order by created_at""",
                    new MapSqlParameterSource("t", tenantId).addValue("ids", itemIds),
                    rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getString(2)); });
        }
        return out;
    }
}
