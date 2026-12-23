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

    @Override
    @Transactional(readOnly = true)
    public List<Item> substitutes(UUID tenantId, UUID itemId, int limit) {
        return jdbc.query(SELECT + """
                  and i.id <> :item and exists (select 1 from item src where src.tenant_id = i.tenant_id and src.id = :item
                        and src.composition_key = i.composition_key and lower(src.dosage_form) = lower(i.dosage_form))
                 order by lower(i.name), i.id
                 limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("item", itemId).addValue("limit", limit).addValue("q", ""),
                BillingItemQueries::item);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Bundle> searchBundles(UUID tenantId, String text, int limit) {
        String q = text.toLowerCase(Locale.ROOT);
        String escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("q", q)
                .addValue("pattern", "%" + escaped + "%").addValue("limit", limit);
        // Only a bundle whose every component can still be sold is offered.
        record Head(UUID id, String code, String name, boolean exact) {
        }
        List<Head> heads = jdbc.query("""
                select b.id, b.code, b.name, (lower(coalesce(b.barcode, '')) = :q or lower(coalesce(b.code, '')) = :q) as exact
                  from item_bundle b
                 where b.tenant_id = :tenantId and b.is_active
                   and (lower(b.name) like :pattern escape '\\' or lower(coalesce(b.code, '')) like :pattern escape '\\'
                        or lower(coalesce(b.barcode, '')) = :q)
                   and not exists (select 1 from item_bundle_line l join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                                    where l.bundle_id = b.id and l.tenant_id = b.tenant_id and (not i.is_active or i.discontinued_at is not null))
                 order by exact desc, lower(b.name), b.id limit :limit""", p,
                (rs, n) -> new Head(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"), rs.getBoolean("exact")));
        if (heads.isEmpty()) {
            return List.of();
        }
        java.util.Map<UUID, List<BundlePart>> parts = new java.util.HashMap<>();
        jdbc.query("select bundle_id, item_id, qty from item_bundle_line where tenant_id = :tenantId and bundle_id in (:ids) order by line_no",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", heads.stream().map(Head::id).toList()),
                rs -> {
                    parts.computeIfAbsent(rs.getObject("bundle_id", UUID.class), k -> new java.util.ArrayList<>())
                            .add(new BundlePart(rs.getObject("item_id", UUID.class), rs.getBigDecimal("qty")));
                });
        return heads.stream().map(h -> new Bundle(h.id(), h.code(), h.name(), h.exact(), parts.getOrDefault(h.id(), List.of()))).toList();
    }

    private static Item item(ResultSet rs, int n) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("generic_name"), rs.getString("composition"), rs.getString("manufacturer_name"),
                rs.getString("pack_label"), rs.getBigDecimal("pack_quantity"), rs.getString("hsn_code"),
                rs.getString("schedule"), rs.getBoolean("discontinued"), rs.getBoolean("barcode_match"));
    }
}
