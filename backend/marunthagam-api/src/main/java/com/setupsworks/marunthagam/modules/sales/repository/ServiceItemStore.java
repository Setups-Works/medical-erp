package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code service_item}: what the counter bills without stock (POS-26). */
@Repository
public class ServiceItemStore {

    public record Values(String name, String sacCode, BigDecimal rate, BigDecimal gstRate, boolean gstExempt,
            boolean active) {
    }

    public record Row(UUID id, Values values, long version) {
    }

    private static final String SELECT = """
            select id, name, sac_code, rate, gst_rate, gst_exempt, is_active, version from service_item
             where tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    ServiceItemStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> all(UUID tenantId, boolean activeOnly) {
        return jdbc.query(SELECT + (activeOnly ? " and is_active" : "") + " order by lower(name), id",
                new MapSqlParameterSource("tenantId", tenantId), ServiceItemStore::row);
    }

    public List<Row> find(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : jdbc.query(SELECT + " and id in (:ids)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids), ServiceItemStore::row);
    }

    public Optional<Row> lock(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and id = :id for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ServiceItemStore::row).stream()
                .findFirst();
    }

    public void insert(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                insert into service_item (id, tenant_id, name, sac_code, rate, gst_rate, gst_exempt, is_active,
                       created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :sac, :rate, :gst, :exempt, :active, :now, :by, :now, :by)""",
                params(tenantId, id, v, userId, now));
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update service_item set name = :name, sac_code = :sac, rate = :rate, gst_rate = :gst,
                       gst_exempt = :exempt, is_active = :active, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("sac", v.sacCode()).addValue("rate", v.rate()).addValue("gst", v.gstRate())
                .addValue("exempt", v.gstExempt()).addValue("active", v.active()).addValue("now", Timestamp.from(now))
                .addValue("by", userId, Types.OTHER);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class),
                new Values(rs.getString("name"), rs.getString("sac_code"), rs.getBigDecimal("rate"),
                        rs.getBigDecimal("gst_rate"), rs.getBoolean("gst_exempt"), rs.getBoolean("is_active")),
                rs.getLong("version"));
    }
}
