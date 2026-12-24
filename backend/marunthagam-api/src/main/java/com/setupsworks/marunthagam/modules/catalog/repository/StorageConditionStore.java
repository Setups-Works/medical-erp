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

/** Storage conditions (CAT-06): name, optional temperature range, cold-chain flag. Plain JDBC under the caller's RLS. */
@Repository
public class StorageConditionStore {

    public record Values(String name, BigDecimal minTempC, BigDecimal maxTempC, boolean coldChain, boolean active) {
    }

    public record Row(UUID id, Values values, Instant updatedAt, long version) {
    }

    private static final String SELECT = """
            select id, name, min_temp_c, max_temp_c, cold_chain, is_active, updated_at, version
              from storage_condition where tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getString("name"), rs.getBigDecimal("min_temp_c"), rs.getBigDecimal("max_temp_c"),
                    rs.getBoolean("cold_chain"), rs.getBoolean("is_active")),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    StorageConditionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> list(UUID tenantId, Boolean active) {
        return jdbc.query(SELECT + (active == null ? "" : " and is_active = :active") + " order by lower(name), id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("active", active), ROW);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public boolean nameTaken(UUID tenantId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from storage_condition where tenant_id = :tenantId
                                  and lower(name) = lower(:name) and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("name", name)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into storage_condition (id, tenant_id, name, min_temp_c, max_temp_c, cold_chain, is_active,
                                               created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :min, :max, :coldChain, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update storage_condition set name = :name, min_temp_c = :min, max_temp_c = :max,
                       cold_chain = :coldChain, is_active = :active, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("min", v.minTempC()).addValue("max", v.maxTempC()).addValue("coldChain", v.coldChain())
                .addValue("active", v.active()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }
}
