package com.setupsworks.marunthagam.modules.reporting.repository;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Insider-fraud detection tables and the signals the rules read, over plain JDBC (SEC-05), under the caller's RLS tenant and filtered on {@code tenant_id} too. */
@Repository
public class FraudStore {

    public record Rule(String code, String label, String description, String unit, BigDecimal defaultThreshold, int defaultWindow, boolean usesHours, Integer defaultOpenHour, Integer defaultCloseHour, List<String> auditEntities) {
    }

    public record Config(String ruleCode, boolean enabled, BigDecimal threshold, int windowDays, Integer openHour, Integer closeHour, long version) {
    }

    public record Hit(UUID userId, BigDecimal value) {
    }

    public record Alert(UUID id, String ruleCode, UUID userId, String userName, LocalDate day, BigDecimal value, BigDecimal threshold, int windowDays, String detail, String status, Instant decidedAt, String decidedBy, Instant createdAt, long version, long notes) {
    }

    public record AlertPage(List<Alert> rows, long total) {
    }

    public record Note(UUID id, String note, String kind, Instant at, String by) {
    }

    private static final String ALERT_SELECT = """
            select a.id, a.rule_code, a.user_id, u.full_name, a.day, a.value, a.threshold, a.window_days, a.detail, a.status, a.decided_at, d.full_name as decided_by, a.created_at, a.version,
                   (select count(*) from fraud_case_note n where n.alert_id = a.id) as notes
              from fraud_alert a left join app_user u on u.id = a.user_id left join app_user d on d.id = a.decided_by """;

    private final NamedParameterJdbcTemplate jdbc;

    FraudStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- rules

    public List<Rule> rules() {
        return jdbc.query("select code, label, description, unit, default_threshold, default_window, uses_hours, default_open_hour, default_close_hour, audit_entities from fraud_rule order by sort_order", (rs, n) -> {
            Array a = rs.getArray("audit_entities");
            List<String> entities;
            try {
                entities = a == null ? List.of() : List.of((String[]) a.getArray());
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException(e);
            }
            return new Rule(rs.getString("code"), rs.getString("label"), rs.getString("description"), rs.getString("unit"), rs.getBigDecimal("default_threshold"), rs.getInt("default_window"), rs.getBoolean("uses_hours"),
                    (Integer) rs.getObject("default_open_hour"), (Integer) rs.getObject("default_close_hour"), entities);
        });
    }

    public List<Config> configs(UUID tenantId) {
        return jdbc.query("select rule_code, enabled, threshold, window_days, open_hour, close_hour, version from fraud_rule_config where tenant_id = :t", new MapSqlParameterSource("t", tenantId),
                (rs, n) -> new Config(rs.getString("rule_code"), rs.getBoolean("enabled"), rs.getBigDecimal("threshold"), rs.getInt("window_days"), (Integer) rs.getObject("open_hour"), (Integer) rs.getObject("close_hour"), rs.getLong("version")));
    }

    public void insertConfig(UUID tenantId, String code, boolean enabled, BigDecimal threshold, int window, Integer open, Integer close, UUID by, Instant now) {
        jdbc.update("insert into fraud_rule_config (tenant_id, rule_code, enabled, threshold, window_days, open_hour, close_hour, updated_at, updated_by) values (:t, :c, :e, :th, :w, :o, :cl, :now, :by)",
                new MapSqlParameterSource("t", tenantId).addValue("c", code).addValue("e", enabled).addValue("th", threshold).addValue("w", window).addValue("o", open).addValue("cl", close).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public boolean updateConfig(UUID tenantId, String code, long version, boolean enabled, BigDecimal threshold, int window, Integer open, Integer close, UUID by, Instant now) {
        return jdbc.update("update fraud_rule_config set enabled = :e, threshold = :th, window_days = :w, open_hour = :o, close_hour = :cl, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and rule_code = :c and version = :v",
                new MapSqlParameterSource("t", tenantId).addValue("c", code).addValue("v", version).addValue("e", enabled).addValue("th", threshold).addValue("w", window).addValue("o", open).addValue("cl", close).addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- the signals: per person, what they did in [from, to)

    private static MapSqlParameterSource range(UUID tenantId, Instant from, Instant to) {
        return new MapSqlParameterSource("t", tenantId).addValue("f", Timestamp.from(from)).addValue("to", Timestamp.from(to));
    }

    private List<Hit> hits(String sql, MapSqlParameterSource p) {
        return jdbc.query(sql, p, (rs, n) -> new Hit(rs.getObject("u", UUID.class), rs.getBigDecimal("v")));
    }

    public List<Hit> signal(String code, UUID tenantId, Instant from, Instant to, Integer openHour, Integer closeHour, List<String> auditEntities) {
        MapSqlParameterSource p = range(tenantId, from, to);
        return switch (code) {
            case "VOID" -> hits("select updated_by as u, count(*) as v from sales_invoice where tenant_id = :t and status = 'CANCELLED' and cancelled_at >= :f and cancelled_at < :to and updated_by is not null group by 1", p);
            case "REPRINT" -> hits("select printed_by as u, count(*) as v from sales_print_log where tenant_id = :t and copy_no > 1 and printed_at >= :f and printed_at < :to and printed_by is not null group by 1", p);
            case "DISCOUNT" -> hits("""
                    select i.created_by as u, count(distinct i.id) as v from approval_request a join sales_invoice i on i.idempotency_key = a.entity_id and i.tenant_id = a.tenant_id
                     where a.tenant_id = :t and a.approval_type = 'DISCOUNT' and a.status = 'APPROVED' and i.status = 'POSTED' and i.posted_at >= :f and i.posted_at < :to and i.created_by is not null group by 1""", p);
            case "RETURN_NO_BILL" -> hits("select created_by as u, count(*) as v from sales_return where tenant_id = :t and status = 'POSTED' and sales_invoice_id is null and posted_at >= :f and posted_at < :to and created_by is not null group by 1", p);
            case "WRITE_OFF" -> hits("""
                    select a.created_by as u, count(*) as v from stock_adjustment a join stock_adjustment_reason r on r.code = a.reason_code
                     where a.tenant_id = :t and a.status = 'APPROVED' and r.direction = 'DECREASE' and a.decided_at >= :f and a.decided_at < :to group by 1""", p);
            case "PRICE_EDIT" -> hits("""
                    select a.user_id as u, count(*) as v from audit_log a
                     where a.tenant_id = :t and a.entity_type = any(cast(:entities as text[])) and a.user_id is not null and a.at >= :f and a.at < :to
                       and exists (select 1 from cash_shift s where s.tenant_id = a.tenant_id and s.opened_at <= a.at and (s.closed_at is null or s.closed_at > a.at)) group by 1""",
                    p.addValue("entities", auditEntities.toArray(new String[0])));
            case "AFTER_HOURS" -> hits("""
                    select created_by as u, count(*) as v from sales_invoice where tenant_id = :t and status = 'POSTED' and posted_at >= :f and posted_at < :to and created_by is not null
                       and (extract(hour from posted_at at time zone 'Asia/Kolkata') < :open or extract(hour from posted_at at time zone 'Asia/Kolkata') >= :close) group by 1""",
                    p.addValue("open", openHour).addValue("close", closeHour));
            case "FEFO_OVERRIDE" -> hits("""
                    select i.created_by as u, count(*) as v from sales_line l join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where l.tenant_id = :t and i.status = 'POSTED' and l.fefo_override_reason is not null and i.posted_at >= :f and i.posted_at < :to and i.created_by is not null group by 1""", p);
            case "CASH_SHORTFALL" -> hits("select closed_by as u, sum(-variance) as v from cash_shift where tenant_id = :t and status = 'CLOSED' and variance < 0 and closed_at >= :f and closed_at < :to group by 1", p);
            default -> List.of();
        };
    }

    // ---------------------------------------------------------------- alerts and notes

    /** True when the alert is new (one per rule, person and day). */
    public boolean insertAlert(UUID tenantId, UUID id, String rule, UUID userId, LocalDate day, BigDecimal value, BigDecimal threshold, int window, String detail, Instant now) {
        return jdbc.update("""
                insert into fraud_alert (id, tenant_id, rule_code, user_id, day, value, threshold, window_days, detail, created_at, updated_at)
                values (:id, :t, :r, :u, :d, :v, :th, :w, :detail, :now, :now) on conflict (tenant_id, rule_code, user_id, day) do nothing""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("r", rule).addValue("u", userId).addValue("d", java.sql.Date.valueOf(day)).addValue("v", value).addValue("th", threshold).addValue("w", window)
                        .addValue("detail", detail).addValue("now", Timestamp.from(now))) == 1;
    }

    private static final org.springframework.jdbc.core.RowMapper<Alert> ALERT = (rs, n) -> new Alert(rs.getObject("id", UUID.class), rs.getString("rule_code"), rs.getObject("user_id", UUID.class), rs.getString("full_name"), rs.getDate("day").toLocalDate(),
            rs.getBigDecimal("value"), rs.getBigDecimal("threshold"), rs.getInt("window_days"), rs.getString("detail"), rs.getString("status"), rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getString("decided_by"),
            rs.getTimestamp("created_at").toInstant(), rs.getLong("version"), rs.getLong("notes"));

    public AlertPage alerts(UUID tenantId, String status, String rule, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("s", status).addValue("r", rule).addValue("limit", limit).addValue("offset", offset);
        String where = " where a.tenant_id = :t and (cast(:s as text) is null or a.status = :s) and (cast(:r as text) is null or a.rule_code = :r)";
        List<Alert> rows = jdbc.query(ALERT_SELECT + where + " order by a.day desc, a.created_at desc, a.id limit :limit offset :offset", p, ALERT);
        long total = jdbc.queryForObject("select count(*) from fraud_alert a" + where, p, Long.class);
        return new AlertPage(rows, total);
    }

    public Optional<Alert> alert(UUID tenantId, UUID id) {
        return jdbc.query(ALERT_SELECT + " where a.tenant_id = :t and a.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), ALERT).stream().findFirst();
    }

    public long openCount(UUID tenantId) {
        return jdbc.queryForObject("select count(*) from fraud_alert where tenant_id = :t and status in ('OPEN', 'REVIEWING')", new MapSqlParameterSource("t", tenantId), Long.class);
    }

    /** Moves the case; false when the version moved on or the move is not allowed from the current status. */
    public boolean setStatus(UUID tenantId, UUID id, long version, java.util.Collection<String> from, String status, UUID by, Instant now) {
        boolean closing = status.equals("DISMISSED") || status.equals("CONFIRMED");
        return jdbc.update("update fraud_alert set status = :s, decided_by = :d, decided_at = :da, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v and status in (:from)",
                new MapSqlParameterSource("s", status).addValue("d", closing ? by : null).addValue("da", closing ? Timestamp.from(now) : null).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id).addValue("v", version)
                        .addValue("from", from)) == 1;
    }

    public void insertNote(UUID tenantId, UUID alertId, String note, String kind, UUID by, Instant now) {
        jdbc.update("insert into fraud_case_note (id, tenant_id, alert_id, note, kind, created_at, created_by) values (:id, :t, :a, :n, :k, :now, :by)",
                new MapSqlParameterSource("id", UUID.randomUUID()).addValue("t", tenantId).addValue("a", alertId).addValue("n", note).addValue("k", kind).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public List<Note> notes(UUID tenantId, UUID alertId) {
        return jdbc.query("select n.id, n.note, n.kind, n.created_at, u.full_name from fraud_case_note n left join app_user u on u.id = n.created_by where n.tenant_id = :t and n.alert_id = :a order by n.created_at, n.id",
                new MapSqlParameterSource("t", tenantId).addValue("a", alertId), (rs, n) -> new Note(rs.getObject("id", UUID.class), rs.getString("note"), rs.getString("kind"), rs.getTimestamp("created_at").toInstant(), rs.getString("full_name")));
    }

    /** Across tenants (call as the system): the businesses that have anything to check, i.e. all of them with an active status. */
    public List<UUID> tenants() {
        return jdbc.queryForList("select id from tenant order by id", new MapSqlParameterSource(), UUID.class);
    }
}
