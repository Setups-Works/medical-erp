package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Compositions, the INN to US name map (CAT-21) and switched-off medicines by barcode (CAT-22). */
@Repository
public class DrugReferenceQueries {

    public record Composition(UUID id, String name, String text) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    DrugReferenceQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Composition> compositions(UUID tenantId, Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select id, name, coalesce(composition, generic_name) as salts from item
                 where tenant_id = :tenantId and id in (:ids) order by lower(name), id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", itemIds),
                (rs, n) -> new Composition(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("salts")));
    }

    /** Only the salts whose US name differs. */
    public Map<String, String> usNames(Collection<String> salts) {
        Map<String, String> out = new HashMap<>();
        if (!salts.isEmpty()) {
            jdbc.query("select inn_name, us_name from drug_name_map where inn_name in (:salts)",
                    new MapSqlParameterSource("salts", salts), rs -> {
                        out.put(rs.getString("inn_name"), rs.getString("us_name"));
                    });
        }
        return out;
    }

    public Optional<Composition> inactiveByBarcode(UUID tenantId, String code) {
        return jdbc.query("""
                select i.id, i.name, i.composition as salts from item i
                  join barcode c on c.item_id = i.id and c.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and not i.is_active and lower(c.code) = :code
                 order by i.updated_at desc limit 1""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code.toLowerCase(Locale.ROOT)),
                (rs, n) -> new Composition(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("salts")))
                .stream().findFirst();
    }
}
