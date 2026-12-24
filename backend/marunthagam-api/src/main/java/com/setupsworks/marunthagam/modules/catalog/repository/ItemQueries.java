package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read side of the medicine list: one filtered, paged query on {@code item} joined to its manufacturer. Plain JDBC
 * because the list is a projection over a generated search column; filters are bound parameters and only fixed
 * clause text is joined. Runs under the caller's RLS tenant and filters on {@code tenant_id} too, so the tenant
 * indexes are used.
 */
@Repository
public class ItemQueries {

    /** {@code schedule}: a code, {@link #NO_SCHEDULE} for "not set yet", or null for any. */
    public record Filter(UUID tenantId, String search, UUID manufacturerId, String dosageForm, String schedule,
            Boolean active) {
    }

    public static final String NO_SCHEDULE = "NONE";

    public record Row(UUID id, String code, String name, String printName, String brand, String genericName, String composition,
            UUID manufacturerId, String manufacturerName, String dosageForm, String packType,
            BigDecimal packQuantity, String packLabel, String schedule, Boolean rxRequired, String hsnCode,
            String source, boolean active, boolean discontinued, Instant updatedAt) {
    }

    /** One flagged medicine for the Discontinued items page (CAT-28). */
    public record DiscontinuedRow(UUID id, String code, String name, UUID manufacturerId, String manufacturerName,
            boolean active, LocalDate discontinuedAt, String reason, UUID replacementId, String replacementName,
            long version) {
    }

    public record Named(UUID id, String name) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        Long n = jdbc.queryForObject("select count(*) from item i where " + where(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /**
     * By name; with a search, names that start with it come first (what the counter types is usually the start of
     * the brand), then the rest by name. Ties by id so pages never overlap.
     */
    public List<Row> page(Filter f, int offset, int limit) {
        return fetch(f, offset, limit, f.search() != null);
    }

    /**
     * The same rows as {@link #page} for the file download, but always by name then id (also with a search), so the
     * file reads the same however it was filtered and consecutive batches never overlap.
     */
    public List<Row> exportBatch(Filter f, int offset, int limit) {
        return fetch(f, offset, limit, false);
    }

    private List<Row> fetch(Filter f, int offset, int limit, boolean prefixFirst) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String order = !prefixFirst ? "lower(i.name), i.id"
                : "(lower(i.name) like :prefix escape '\\') desc, lower(i.name), i.id";
        if (prefixFirst) {
            p.addValue("prefix", escape(f.search()) + "%");
        }
        String sql = """
                select i.id, i.code, i.name, i.print_name, i.brand, i.generic_name, i.composition, i.manufacturer_id,
                       m.name as manufacturer_name, i.dosage_form, i.pack_type, i.pack_quantity, i.pack_label,
                       i.schedule, i.rx_required, i.hsn_code, i.source, i.is_active, i.discontinued_at is not null as discontinued, i.updated_at
                  from item i left join manufacturer m on m.id = i.manufacturer_id
                 where\s""" + where(f, p) + " order by " + order + " offset :offset limit :limit";
        p.addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, n) -> row(rs));
    }

    public long countDiscontinued(UUID tenantId, String search) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        Long n = jdbc.queryForObject("select count(*) from item i where " + discontinuedWhere(tenantId, search, p), p,
                Long.class);
        return n == null ? 0 : n;
    }

    /** The flagged medicines, newest discontinuation first, then by name; ties by id so pages never overlap. */
    public List<DiscontinuedRow> discontinuedPage(UUID tenantId, String search, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String sql = """
                select i.id, i.code, i.name, i.manufacturer_id, m.name as manufacturer_name, i.is_active,
                       i.discontinued_at, i.discontinued_reason, i.replacement_item_id, r.name as replacement_name,
                       i.version
                  from item i left join manufacturer m on m.id = i.manufacturer_id
                              left join item r on r.id = i.replacement_item_id and r.tenant_id = i.tenant_id
                 where\s""" + discontinuedWhere(tenantId, search, p)
                + " order by i.discontinued_at desc, lower(i.name), i.id offset :offset limit :limit";
        p.addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, n) -> new DiscontinuedRow(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getObject("manufacturer_id", UUID.class), rs.getString("manufacturer_name"),
                rs.getBoolean("is_active"), rs.getObject("discontinued_at", LocalDate.class),
                rs.getString("discontinued_reason"), rs.getObject("replacement_item_id", UUID.class),
                rs.getString("replacement_name"), rs.getLong("version")));
    }

    private static String discontinuedWhere(UUID tenantId, String search, MapSqlParameterSource p) {
        p.addValue("tenantId", tenantId);
        String where = "i.tenant_id = :tenantId and i.discontinued_at is not null";
        if (search != null) {
            where += " and i.search_text like :pattern escape '\\'";
            p.addValue("pattern", "%" + escape(search) + "%");
        }
        return where;
    }

    /** Manufacturers that have at least one item, by name: the filter shouldn't offer empty choices. */
    public List<Named> manufacturersInUse(UUID tenantId) {
        return jdbc.query("""
                select m.id, m.name from manufacturer m
                 where m.tenant_id = :tenantId and exists (select 1 from item i where i.tenant_id = m.tenant_id
                                                             and i.manufacturer_id = m.id)
                 order by lower(m.name), m.id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Named(rs.getObject("id", UUID.class), rs.getString("name")));
    }

    /** Dosage forms as the tenant's items spell them (they come from DrugDB or the user, not a fixed list). */
    public List<String> dosageFormsInUse(UUID tenantId) {
        return jdbc.queryForList("""
                select min(dosage_form) from item where tenant_id = :tenantId and dosage_form is not null
                 group by lower(dosage_form) order by lower(min(dosage_form))""",
                new MapSqlParameterSource("tenantId", tenantId), String.class);
    }

    /** The drug_schedule list (platform lookup, rule 13): code and label, in order. */
    public List<String[]> schedules() {
        return jdbc.query("""
                select code, label from lookup_option where list_code = 'drug_schedule' and active
                 order by sort_order""", new MapSqlParameterSource(),
                (rs, n) -> new String[] { rs.getString("code"), rs.getString("label") });
    }

    /** The filter as a where clause on {@code item i}; also the base of the bulk update's selection. */
    static String where(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        c.add("i.tenant_id = :tenantId");
        p.addValue("tenantId", f.tenantId());
        if (f.search() != null) {
            c.add("i.search_text like :pattern escape '\\'");
            p.addValue("pattern", "%" + escape(f.search()) + "%");
        }
        if (f.manufacturerId() != null) {
            c.add("i.manufacturer_id = :manufacturerId");
            p.addValue("manufacturerId", f.manufacturerId());
        }
        if (f.dosageForm() != null) {
            c.add("lower(i.dosage_form) = :dosageForm");
            p.addValue("dosageForm", f.dosageForm().toLowerCase(java.util.Locale.ROOT));
        }
        if (NO_SCHEDULE.equals(f.schedule())) {
            c.add("i.schedule is null");
        } else if (f.schedule() != null) {
            c.add("i.schedule = :schedule");
            p.addValue("schedule", f.schedule());
        }
        if (f.active() != null) {
            c.add("i.is_active = :active");
            p.addValue("active", f.active());
        }
        return String.join(" and ", c);
    }

    /** The search text is lower-cased like search_text, and LIKE wildcards typed by the user match literally. */
    private static String escape(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("print_name"), rs.getString("brand"), rs.getString("generic_name"), rs.getString("composition"),
                rs.getObject("manufacturer_id", UUID.class), rs.getString("manufacturer_name"),
                rs.getString("dosage_form"), rs.getString("pack_type"), rs.getBigDecimal("pack_quantity"),
                rs.getString("pack_label"), rs.getString("schedule"), (Boolean) rs.getObject("rx_required"),
                rs.getString("hsn_code"), rs.getString("source"), rs.getBoolean("is_active"),
                rs.getBoolean("discontinued"), rs.getTimestamp("updated_at").toInstant());
    }
}
