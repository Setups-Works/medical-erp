package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The type-ahead search over active medicines: no count and only the columns a picker shows. A scanned barcode is
 * found through the barcode table's unique index; words match {@code item.search_text} (name, brand, generic name,
 * composition, code). Runs under the RLS tenant and filters on {@code tenant_id} too.
 */
@Repository
public class ItemSearchQueries {

    public record Hit(UUID id, String code, String name, String genericName, String composition,
            String manufacturerName, String packLabel, String schedule, Boolean rxRequired, boolean discontinued,
            boolean barcodeMatch) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemSearchQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Exact barcode first, then exact medicine code, then names that start with the text, then by name. */
    public List<Hit> search(UUID tenantId, String text, int limit) {
        String q = text.toLowerCase(Locale.ROOT);
        String escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return jdbc.query("""
                with scanned as (
                    select item_id as id from barcode where tenant_id = :tenantId and lower(code) = :q
                ), found as (
                    select id from scanned
                    union
                    select id from item where tenant_id = :tenantId and search_text like :pattern escape '\\'
                )
                select i.id, i.code, i.name, i.generic_name, i.composition, m.name as manufacturer_name,
                       i.pack_label, i.schedule, i.rx_required, i.discontinued_at is not null as discontinued,
                       exists (select 1 from scanned s where s.id = i.id) as barcode_match
                  from found f
                  join item i on i.id = f.id and i.tenant_id = :tenantId
                  left join manufacturer m on m.id = i.manufacturer_id
                 where i.is_active
                 order by barcode_match desc, (lower(coalesce(i.code, '')) = :q) desc,
                          (lower(i.name) like :prefix escape '\\') desc, lower(i.name), i.id
                 limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("q", q)
                        .addValue("pattern", "%" + escaped + "%").addValue("prefix", escaped + "%")
                        .addValue("limit", limit),
                (rs, n) -> new Hit(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("generic_name"), rs.getString("composition"),
                        rs.getString("manufacturer_name"), rs.getString("pack_label"), rs.getString("schedule"),
                        (Boolean) rs.getObject("rx_required"), rs.getBoolean("discontinued"),
                        rs.getBoolean("barcode_match")));
    }
}
