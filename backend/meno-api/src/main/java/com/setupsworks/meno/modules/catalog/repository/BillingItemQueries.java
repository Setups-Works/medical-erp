package com.setupsworks.meno.modules.catalog.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.meno.modules.catalog.api.BillingItems;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The counter's medicine lookup. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
class BillingItemQueries implements BillingItems {

    private static final String SELECT = """
            select i.id, i.code, i.name, i.generic_name, i.composition, m.name as manufacturer_name, i.pack_label,
                   i.pack_quantity, i.hsn_code, i.schedule, i.discontinued_at is not null as discontinued,
                   exists (select 1 from barcode c where c.tenant_id = i.tenant_id and c.item_id = i.id
                            and lower(c.code) = :q) as barcode_match
              from item i
              left join manufacturer m on m.id = i.manufacturer_id and m.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.is_active
            """;

    private final NamedParameterJdbcTemplate jdbc;

    BillingItemQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Item> search(UUID tenantId, String text, int limit) {
        String q = text.toLowerCase(Locale.ROOT);
        String escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return jdbc.query(SELECT + """
                  and (i.search_text like :pattern escape '\\' or lower(m.name) like :pattern escape '\\'
                       or exists (select 1 from barcode c where c.tenant_id = i.tenant_id and c.item_id = i.id
                                   and lower(c.code) = :q))
                 order by barcode_match desc, (lower(coalesce(i.code, '')) = :q) desc,
                          (lower(i.name) like :prefix escape '\\') desc, lower(i.name), i.id
                 limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("q", q)
                        .addValue("pattern", "%" + escaped + "%").addValue("prefix", escaped + "%")
                        .addValue("limit", limit),
                BillingItemQueries::item);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Item> find(UUID tenantId, Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(SELECT + " and i.id in (:ids)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", itemIds).addValue("q", ""),
                BillingItemQueries::item);
    }

    private static Item item(ResultSet rs, int n) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("generic_name"), rs.getString("composition"), rs.getString("manufacturer_name"),
                rs.getString("pack_label"), rs.getBigDecimal("pack_quantity"), rs.getString("hsn_code"),
                rs.getString("schedule"), rs.getBoolean("discontinued"), rs.getBoolean("barcode_match"));
    }
}
