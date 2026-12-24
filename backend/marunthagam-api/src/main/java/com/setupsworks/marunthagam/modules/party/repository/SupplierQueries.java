package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read side of the supplier list: one filtered, paged query on {@code party} (type SUPPLIER only). Plain JDBC;
 * filters are bound parameters and only fixed clause text is joined. Runs under the caller's RLS tenant and filters
 * on {@code tenant_id} too, so the tenant indexes are used.
 */
@Repository
public class SupplierQueries {

    public static final String TYPE = "SUPPLIER";

    public record Filter(UUID tenantId, String search, Boolean active) {
    }

    public record Row(UUID id, String code, String name, String printName, String gstin, String stateCode,
            String phone, Integer creditDays, boolean active, Instant updatedAt, long version) {
    }

    public record Detail(Row row, Instant createdAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SupplierQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        Long n = jdbc.queryForObject("select count(*) from party p where " + where(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** By name; with a search, names that start with it come first. Ties by id so pages never overlap. */
    public List<Row> page(Filter f, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String order = f.search() == null ? "lower(p.name), p.id"
                : "(lower(p.name) like :prefix escape '\\') desc, lower(p.name), p.id";
        if (f.search() != null) {
            p.addValue("prefix", escape(f.search()) + "%");
        }
        String sql = """
                select p.id, p.code, p.name, p.print_name, p.gstin, p.state_code, p.phone, p.credit_days,
                       p.is_active, p.updated_at, p.version
                  from party p
                 where\s""" + where(f, p) + " order by " + order + " offset :offset limit :limit";
        p.addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(sql, p, (rs, n) -> row(rs));
    }

    /** One supplier of this tenant; empty for a customer, doctor, unknown id or another tenant's id. */
    public Optional<Detail> findById(UUID tenantId, UUID id) {
        return jdbc.query("""
                select p.id, p.code, p.name, p.print_name, p.gstin, p.state_code, p.phone, p.credit_days,
                       p.is_active, p.updated_at, p.version, p.created_at
                  from party p
                 where p.tenant_id = :tenantId and p.party_type = :type and p.id = :id""",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("type", TYPE).addValue("id", id),
                (rs, n) -> new Detail(row(rs), rs.getTimestamp("created_at").toInstant())).stream().findFirst();
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        c.add("p.tenant_id = :tenantId");
        c.add("p.party_type = :type");
        p.addValue("tenantId", f.tenantId()).addValue("type", TYPE);
        if (f.search() != null) {
            c.add("(lower(p.name) like :pattern escape '\\' or lower(p.code) like :pattern escape '\\'"
                    + " or lower(p.gstin) like :pattern escape '\\' or p.phone like :pattern escape '\\')");
            p.addValue("pattern", "%" + escape(f.search()) + "%");
        }
        if (f.active() != null) {
            c.add("p.is_active = :active");
            p.addValue("active", f.active());
        }
        return String.join(" and ", c);
    }

    /** The search text is lower-cased, and LIKE wildcards typed by the user match literally. */
    private static String escape(String s) {
        return s.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("print_name"), rs.getString("gstin"), rs.getString("state_code"),
                rs.getString("phone"), (Integer) rs.getObject("credit_days"), rs.getBoolean("is_active"),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }
}
