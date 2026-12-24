package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Drug schedules with what the tenant has recorded about each (CAT-03). The schedules come from the platform list
 * {@code lookup_option} ('drug_schedule'); a tenant's rule row exists only once something was recorded. Plain JDBC under
 * the caller's RLS tenant, filtering on {@code tenant_id} as well.
 */
@Repository
public class ScheduleRuleStore {

    /** What the pharmacy recorded; null = not confirmed yet. */
    public record Values(Boolean rxRequired, Boolean registerRequired, Integer retentionYears, String source) {
    }

    /** {@code version} is 0 while there is no row. {@code itemCount}: medicines classified under the schedule. */
    public record Row(String code, String label, Values values, long itemCount, Instant updatedAt, long version) {
    }

    private static final String SELECT = """
            select o.code, o.label, r.rx_required, r.register_required, r.retention_years, r.source, r.updated_at,
                   coalesce(r.version, 0) as version,
                   (select count(*) from item i where i.tenant_id = :tenantId and i.schedule = o.code) as item_count
              from lookup_option o
              left join schedule_rule r on r.tenant_id = :tenantId and r.schedule_code = o.code
             where o.list_code = 'drug_schedule' and o.active""";

    private static final RowMapper<Row> ROW = (rs, n) -> {
        Timestamp at = rs.getTimestamp("updated_at");
        return new Row(rs.getString("code"), rs.getString("label"),
                new Values((Boolean) rs.getObject("rx_required"), (Boolean) rs.getObject("register_required"),
                        (Integer) rs.getObject("retention_years"), rs.getString("source")),
                rs.getLong("item_count"), at == null ? null : at.toInstant(), rs.getLong("version"));
    };

    private final NamedParameterJdbcTemplate jdbc;

    ScheduleRuleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> list(UUID tenantId) {
        return jdbc.query(SELECT + " order by o.sort_order", new MapSqlParameterSource("tenantId", tenantId), ROW);
    }

    /** {@code forUpdate} locks the tenant's rule row (when there is one) until the transaction ends. */
    public Optional<Row> find(UUID tenantId, String code, boolean forUpdate) {
        if (forUpdate) {
            jdbc.query("select 1 from schedule_rule where tenant_id = :tenantId and schedule_code = :code for update",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("code", code), (rs, n) -> 1);
        }
        return jdbc.query(SELECT + " and o.code = :code", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("code", code), ROW).stream().findFirst();
    }

    /** Medicines with no schedule yet (the Edit medicine form leaves it empty until a pharmacist confirms it). */
    public long unclassifiedItems(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from item where tenant_id = :tenantId and schedule is null",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    public void insert(UUID tenantId, String code, Values v, UUID userId, Instant now) {
        jdbc.update("""
                insert into schedule_rule (tenant_id, schedule_code, rx_required, register_required, retention_years,
                                           source, created_at, created_by, updated_at, updated_by)
                values (:tenantId, :code, :rx, :register, :years, :source, :now, :userId, :now, :userId)""",
                params(tenantId, code, v, userId, now));
    }

    public void update(UUID tenantId, String code, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update schedule_rule set rx_required = :rx, register_required = :register, retention_years = :years,
                       source = :source, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and schedule_code = :code""", params(tenantId, code, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, String code, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("code", code).addValue("rx", v.rxRequired())
                .addValue("register", v.registerRequired()).addValue("years", v.retentionYears())
                .addValue("source", v.source()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }
}
