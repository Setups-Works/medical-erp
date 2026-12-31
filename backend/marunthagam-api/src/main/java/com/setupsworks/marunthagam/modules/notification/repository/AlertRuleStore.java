package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The alert-rule list (platform data) and a business's choices on it: plain JDBC under the caller's RLS tenant. */
@Repository
public class AlertRuleStore {

    public record RuleType(String code, int sortOrder, String label, String description, String thresholdUnit,
            Integer minValue, Integer maxValue, Integer defaultThreshold, boolean defaultEnabled) {
    }

    /** What a business stored for one rule; absent = the rule's defaults. */
    public record Choice(UUID id, String typeCode, boolean enabled, Integer threshold, long version) {
    }

    private static final String TYPE_SQL = "select code, sort_order, label, description, threshold_unit, min_value, "
            + "max_value, default_threshold, default_enabled from alert_rule_type ";

    private static final RowMapper<RuleType> TYPE = (rs, n) -> new RuleType(rs.getString("code"),
            rs.getInt("sort_order"), rs.getString("label"), rs.getString("description"),
            rs.getString("threshold_unit"), (Integer) rs.getObject("min_value"), (Integer) rs.getObject("max_value"),
            (Integer) rs.getObject("default_threshold"), rs.getBoolean("default_enabled"));

    private static final RowMapper<Choice> CHOICE = (rs, n) -> new Choice(rs.getObject("id", UUID.class),
            rs.getString("type_code"), rs.getBoolean("enabled"), (Integer) rs.getObject("threshold"),
            rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    AlertRuleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<RuleType> types() {
        return jdbc.query(TYPE_SQL + "order by sort_order", TYPE);
    }

    public Optional<RuleType> type(String code) {
        return jdbc.query(TYPE_SQL + "where code = :code", new MapSqlParameterSource("code", code), TYPE)
                .stream().findFirst();
    }

    public List<Choice> choices(UUID tenantId) {
        return jdbc.query("select id, type_code, enabled, threshold, version from alert_rule where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), CHOICE);
    }

    public Optional<Choice> choice(UUID tenantId, String typeCode) {
        return jdbc.query("select id, type_code, enabled, threshold, version from alert_rule "
                + "where tenant_id = :t and type_code = :c",
                new MapSqlParameterSource("t", tenantId).addValue("c", typeCode), CHOICE).stream().findFirst();
    }

    /** First choice for a rule: stored as version 1, so 0 always means "never saved". A concurrent first save hits the unique key and the caller answers 409. */
    public void insert(UUID tenantId, String typeCode, boolean enabled, Integer threshold, UUID by, Instant now) {
        jdbc.update("""
                insert into alert_rule (id, tenant_id, type_code, enabled, threshold, created_at, created_by,
                    updated_at, updated_by, version)
                values (:id, :t, :c, :enabled, :threshold, :now, :by, :now, :by, 1)""",
                new MapSqlParameterSource("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7())
                        .addValue("t", tenantId).addValue("c", typeCode).addValue("enabled", enabled)
                        .addValue("threshold", threshold).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    /** Changes a stored choice only if it still has {@code version}; true when it did. */
    public boolean update(UUID tenantId, String typeCode, long version, boolean enabled, Integer threshold, UUID by,
            Instant now) {
        return jdbc.update("""
                update alert_rule set enabled = :enabled, threshold = :threshold, updated_at = :now, updated_by = :by,
                    version = version + 1
                where tenant_id = :t and type_code = :c and version = :version""",
                new MapSqlParameterSource("t", tenantId).addValue("c", typeCode).addValue("version", version)
                        .addValue("enabled", enabled).addValue("threshold", threshold)
                        .addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }
}
