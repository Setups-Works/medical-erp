package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Unit conversions (CAT-17): plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well. */
@Repository
public class UnitConversionStore {

    /** A conversion with the names of both units. */
    public record Row(UUID id, UUID fromId, String fromCode, String fromName, UUID toId, String toCode, String toName,
            BigDecimal factor, Instant updatedAt, long version) {
    }

    private static final String SELECT = """
            select c.id, c.from_unit_id, f.code as from_code, f.name as from_name, c.to_unit_id, t.code as to_code,
                   t.name as to_name, c.factor, c.updated_at, c.version
              from unit_conversion c
              join unit f on f.id = c.from_unit_id and f.tenant_id = c.tenant_id
              join unit t on t.id = c.to_unit_id and t.tenant_id = c.tenant_id
             where c.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("from_unit_id", UUID.class), rs.getString("from_code"), rs.getString("from_name"),
            rs.getObject("to_unit_id", UUID.class), rs.getString("to_code"), rs.getString("to_name"),
            rs.getBigDecimal("factor"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    UnitConversionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> all(UUID tenantId) {
        return jdbc.query(SELECT + " order by lower(f.name), c.id", new MapSqlParameterSource("tenantId", tenantId),
                ROW);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update" would also lock the joined unit rows; lock only the conversion.
        return jdbc.query(SELECT + " and c.id = :id" + (forUpdate ? " for update of c" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public boolean fromTaken(UUID tenantId, UUID fromUnitId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from unit_conversion where tenant_id = :tenantId and from_unit_id = :from)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", fromUnitId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public UUID insert(UUID tenantId, UUID fromUnitId, UUID toUnitId, BigDecimal factor, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into unit_conversion (id, tenant_id, from_unit_id, to_unit_id, factor, created_at, created_by,
                                             updated_at, updated_by)
                values (:id, :tenantId, :from, :to, :factor, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("from", fromUnitId)
                        .addValue("to", toUnitId).addValue("factor", factor).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    public void updateFactor(UUID tenantId, UUID id, BigDecimal factor, UUID userId, Instant now) {
        jdbc.update("""
                update unit_conversion set factor = :factor, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("id", id).addValue("factor", factor).addValue("now", Timestamp.from(now))
                .addValue("userId", userId));
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from unit_conversion where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id));
    }
}
