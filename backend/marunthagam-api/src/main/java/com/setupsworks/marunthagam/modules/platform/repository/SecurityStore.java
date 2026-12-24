package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on the security assurance tables (V202612182300). Every table is open only to the platform realm (RLS),
 * so callers run as staff or, for the detection job and the event writer, in the system context.
 */
@Repository
public class SecurityStore {

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecuritySetting")
    public record Setting(String code, String label, int value, String unit, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityChoice")
    public record Choice(String code, String label) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecuritySeverity")
    public record Severity(String code, String label, int patchDays) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityFinding")
    public record Finding(UUID id, String source, String severity, String title, String detail, String reference,
            String status, LocalDate foundOn, LocalDate dueOn, LocalDate resolvedOn, boolean overdue, Instant updatedAt,
            long version) {
    }

    public record Incident(UUID id, String title, String summary, String severity, String status, Instant detectedAt,
            boolean certinReportable, Instant certinDueAt, Instant certinReportedAt, String certinReference,
            Instant resolvedAt, Instant updatedAt, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityCertification")
    public record Certification(String code, String label, String status, LocalDate targetOn, LocalDate lastOn,
            String note, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityControl")
    public record Control(String code, String area, String label, String status, String evidence, long version) {
    }

    public record ReviewRow(UUID id, String releaseLabel, Instant createdAt, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityCheck")
    public record Check(String chapter, String chapterLabel, String result, String note, Instant checkedAt) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityRule")
    public record Rule(String code, String label, String description, String source, String match, String measure,
            String groupBy, int threshold, int windowMinutes, Integer outsideFrom, Integer outsideTo, String severity,
            boolean enabled, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "SecurityAlert")
    public record Alert(UUID id, String ruleCode, String ruleLabel, String severity, Instant at, String subject,
            UUID tenantId, String tenantName, int hits, String detail, String status, Instant handledAt, long version) {
    }

    /** One subject that reached a rule's threshold. */
    public record Hit(String subject, UUID tenantId, long hits) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SecurityStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant at(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static LocalDate day(ResultSet rs, String col) throws SQLException {
        java.sql.Date d = rs.getDate(col);
        return d == null ? null : d.toLocalDate();
    }

    private static Integer nullableInt(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    // ---------------------------------------------------------------- settings and choices
    public List<Setting> settings() {
        return jdbc.query("select code, label, int_value, unit, version from security_setting order by code",
                (rs, i) -> new Setting(rs.getString("code"), rs.getString("label"), rs.getInt("int_value"),
                        rs.getString("unit"), rs.getLong("version")));
    }

    public Optional<Setting> setting(String code) {
        return settings().stream().filter(s -> s.code().equals(code)).findFirst();
    }

    public boolean updateSetting(String code, long version, int value, UUID by, Instant now) {
        return jdbc.update("""
                update security_setting set int_value = :v, updated_at = :now, updated_by = :by, version = version + 1
                where code = :c and version = :ver""",
                new MapSqlParameterSource("c", code).addValue("ver", version).addValue("v", value)
                        .addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    public List<Severity> severities() {
        return jdbc.query("select code, label, patch_days from security_severity order by sort_order",
                (rs, i) -> new Severity(rs.getString("code"), rs.getString("label"), rs.getInt("patch_days")));
    }

    public List<Choice> sources() {
        return jdbc.query("select code, label from security_finding_source order by sort_order",
                (rs, i) -> new Choice(rs.getString("code"), rs.getString("label")));
    }

    public List<Choice> chapters() {
        return jdbc.query("select code, label from asvs_chapter order by sort_order",
                (rs, i) -> new Choice(rs.getString("code"), rs.getString("label")));
    }

    // ---------------------------------------------------------------- findings
    private static final String FINDING_SELECT = """
            select id, source, severity, title, detail, reference, status, found_on, due_on, resolved_on, updated_at,
                   version, (status in ('OPEN', 'IN_PROGRESS') and due_on < :today) as overdue
            from security_finding""";

    private static Finding finding(ResultSet rs, int i) throws SQLException {
        return new Finding(rs.getObject("id", UUID.class), rs.getString("source"), rs.getString("severity"),
                rs.getString("title"), rs.getString("detail"), rs.getString("reference"), rs.getString("status"),
                day(rs, "found_on"), day(rs, "due_on"), day(rs, "resolved_on"), rs.getBoolean("overdue"),
                at(rs, "updated_at"), rs.getLong("version"));
    }

    /** Filters are optional; open ones first, then by due date. */
    public List<Finding> findings(LocalDate today, String status, String source, String severity, String q, int limit) {
        StringBuilder sql = new StringBuilder(FINDING_SELECT).append(" where true");
        MapSqlParameterSource p = new MapSqlParameterSource("today", java.sql.Date.valueOf(today)).addValue("limit", limit);
        if (status != null && !status.isBlank()) {
            sql.append(" and status = :status");
            p.addValue("status", status);
        }
        if (source != null && !source.isBlank()) {
            sql.append(" and source = :source");
            p.addValue("source", source);
        }
        if (severity != null && !severity.isBlank()) {
            sql.append(" and severity = :severity");
            p.addValue("severity", severity);
        }
        if (q != null && !q.isBlank()) {
            sql.append(" and (lower(title) like :q or lower(reference) like :q)");
            p.addValue("q", "%" + q.trim().toLowerCase() + "%");
        }
        sql.append(" order by (status in ('FIXED', 'ACCEPTED_RISK')), due_on, id limit :limit");
        return jdbc.query(sql.toString(), p, SecurityStore::finding);
    }

    public Optional<Finding> finding(UUID id, LocalDate today) {
        return jdbc.query(FINDING_SELECT + " where id = :id",
                new MapSqlParameterSource("id", id).addValue("today", java.sql.Date.valueOf(today)),
                SecurityStore::finding).stream().findFirst();
    }

    public void insertFinding(UUID id, String source, String severity, String title, String detail, String reference,
            LocalDate foundOn, LocalDate dueOn, UUID by, Instant now) {
        jdbc.update("""
                insert into security_finding (id, source, severity, title, detail, reference, found_on, due_on,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :s, :sev, :t, :d, :r, :f, :due, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("s", source).addValue("sev", severity)
                        .addValue("t", title).addValue("d", detail).addValue("r", reference)
                        .addValue("f", java.sql.Date.valueOf(foundOn)).addValue("due", java.sql.Date.valueOf(dueOn))
                        .addValue("now", ts(now)).addValue("by", by));
    }

    public boolean updateFinding(UUID id, long version, String severity, String title, String detail, String reference,
            String status, LocalDate dueOn, LocalDate resolvedOn, UUID by, Instant now) {
        return jdbc.update("""
                update security_finding set severity = :sev, title = :t, detail = :d, reference = :r, status = :st,
                    due_on = :due, resolved_on = :res, updated_at = :now, updated_by = :by, version = version + 1
                where id = :id and version = :v""",
                new MapSqlParameterSource("id", id).addValue("v", version).addValue("sev", severity)
                        .addValue("t", title).addValue("d", detail).addValue("r", reference).addValue("st", status)
                        .addValue("due", java.sql.Date.valueOf(dueOn))
                        .addValue("res", resolvedOn == null ? null : java.sql.Date.valueOf(resolvedOn))
                        .addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- incidents
    private static final String INCIDENT_SELECT = """
            select id, title, summary, severity, status, detected_at, certin_reportable, certin_due_at,
                   certin_reported_at, certin_reference, resolved_at, updated_at, version from security_incident""";

    private static Incident incident(ResultSet rs, int i) throws SQLException {
        return new Incident(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("summary"),
                rs.getString("severity"), rs.getString("status"), at(rs, "detected_at"),
                rs.getBoolean("certin_reportable"), at(rs, "certin_due_at"), at(rs, "certin_reported_at"),
                rs.getString("certin_reference"), at(rs, "resolved_at"), at(rs, "updated_at"), rs.getLong("version"));
    }

    public List<Incident> incidents(String status, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("limit", limit);
        String where = "";
        if (status != null && !status.isBlank()) {
            where = " where status = :status";
            p.addValue("status", status);
        }
        return jdbc.query(INCIDENT_SELECT + where + " order by (status = 'RESOLVED'), detected_at desc, id limit :limit",
                p, SecurityStore::incident);
    }

    public Optional<Incident> incident(UUID id) {
        return jdbc.query(INCIDENT_SELECT + " where id = :id", new MapSqlParameterSource("id", id),
                SecurityStore::incident).stream().findFirst();
    }

    public void insertIncident(UUID id, String title, String summary, String severity, Instant detectedAt,
            boolean reportable, Instant dueAt, UUID by, Instant now) {
        jdbc.update("""
                insert into security_incident (id, title, summary, severity, detected_at, certin_reportable,
                    certin_due_at, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :s, :sev, :det, :rep, :due, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", title).addValue("s", summary)
                        .addValue("sev", severity).addValue("det", ts(detectedAt)).addValue("rep", reportable)
                        .addValue("due", ts(dueAt)).addValue("now", ts(now)).addValue("by", by));
    }

    public boolean updateIncident(UUID id, long version, String title, String summary, String severity, String status,
            boolean reportable, Instant dueAt, Instant resolvedAt, UUID by, Instant now) {
        return jdbc.update("""
                update security_incident set title = :t, summary = :s, severity = :sev, status = :st,
                    certin_reportable = :rep, certin_due_at = :due, resolved_at = :res, updated_at = :now,
                    updated_by = :by, version = version + 1
                where id = :id and version = :v""",
                new MapSqlParameterSource("id", id).addValue("v", version).addValue("t", title).addValue("s", summary)
                        .addValue("sev", severity).addValue("st", status).addValue("rep", reportable)
                        .addValue("due", ts(dueAt)).addValue("res", ts(resolvedAt)).addValue("now", ts(now))
                        .addValue("by", by)) == 1;
    }

    public boolean reportIncident(UUID id, long version, Instant reportedAt, String reference, UUID by, Instant now) {
        return jdbc.update("""
                update security_incident set certin_reported_at = :rep, certin_reference = :ref, updated_at = :now,
                    updated_by = :by, version = version + 1
                where id = :id and version = :v and certin_reportable and certin_reported_at is null""",
                new MapSqlParameterSource("id", id).addValue("v", version).addValue("rep", ts(reportedAt))
                        .addValue("ref", reference).addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- certifications and controls
    public List<Certification> certifications() {
        return jdbc.query("""
                select code, label, status, target_on, last_on, note, version from security_certification
                order by sort_order""", (rs, i) -> new Certification(rs.getString("code"), rs.getString("label"),
                rs.getString("status"), day(rs, "target_on"), day(rs, "last_on"), rs.getString("note"),
                rs.getLong("version")));
    }

    public boolean updateCertification(String code, long version, String status, LocalDate targetOn, LocalDate lastOn,
            String note, UUID by, Instant now) {
        return jdbc.update("""
                update security_certification set status = :s, target_on = :t, last_on = :l, note = :n,
                    updated_at = :now, updated_by = :by, version = version + 1
                where code = :c and version = :v""",
                new MapSqlParameterSource("c", code).addValue("v", version).addValue("s", status)
                        .addValue("t", targetOn == null ? null : java.sql.Date.valueOf(targetOn))
                        .addValue("l", lastOn == null ? null : java.sql.Date.valueOf(lastOn)).addValue("n", note)
                        .addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    public List<Control> controls() {
        return jdbc.query("select code, area, label, status, evidence, version from security_control order by sort_order",
                (rs, i) -> new Control(rs.getString("code"), rs.getString("area"), rs.getString("label"),
                        rs.getString("status"), rs.getString("evidence"), rs.getLong("version")));
    }

    public boolean updateControl(String code, long version, String status, String evidence, UUID by, Instant now) {
        return jdbc.update("""
                update security_control set status = :s, evidence = :e, updated_at = :now, updated_by = :by,
                    version = version + 1 where code = :c and version = :v""",
                new MapSqlParameterSource("c", code).addValue("v", version).addValue("s", status)
                        .addValue("e", evidence).addValue("now", ts(now)).addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- release reviews (ASVS)
    public List<ReviewRow> reviews() {
        return jdbc.query("select id, release_label, created_at, version from security_release_review order by created_at desc, id desc",
                (rs, i) -> new ReviewRow(rs.getObject("id", UUID.class), rs.getString("release_label"),
                        at(rs, "created_at"), rs.getLong("version")));
    }

    public Optional<ReviewRow> review(UUID id) {
        return jdbc.query("select id, release_label, created_at, version from security_release_review where id = :id",
                new MapSqlParameterSource("id", id), (rs, i) -> new ReviewRow(rs.getObject("id", UUID.class),
                        rs.getString("release_label"), at(rs, "created_at"), rs.getLong("version"))).stream().findFirst();
    }

    /** False when a review for this release already exists. */
    public boolean insertReview(UUID id, String label, UUID by, Instant now) {
        boolean created = jdbc.update("""
                insert into security_release_review (id, release_label, created_at, created_by, updated_at, updated_by)
                values (:id, :l, :now, :by, :now, :by) on conflict (release_label) do nothing""",
                new MapSqlParameterSource("id", id).addValue("l", label).addValue("now", ts(now))
                        .addValue("by", by)) == 1;
        if (created) {
            jdbc.update("insert into security_release_check (review_id, chapter) select :id, code from asvs_chapter",
                    new MapSqlParameterSource("id", id));
        }
        return created;
    }

    public List<Check> checks(UUID reviewId) {
        return jdbc.query("""
                select c.chapter, a.label, c.result, c.note, c.checked_at from security_release_check c
                join asvs_chapter a on a.code = c.chapter where c.review_id = :id order by a.sort_order""",
                new MapSqlParameterSource("id", reviewId), (rs, i) -> new Check(rs.getString("chapter"),
                        rs.getString("label"), rs.getString("result"), rs.getString("note"), at(rs, "checked_at")));
    }

    public boolean updateCheck(UUID reviewId, String chapter, String result, String note, UUID by, Instant now) {
        return jdbc.update("""
                update security_release_check set result = :r, note = :n, checked_at = :at, checked_by = :by
                where review_id = :id and chapter = :c""",
                new MapSqlParameterSource("id", reviewId).addValue("c", chapter).addValue("r", result)
                        .addValue("n", note).addValue("at", result.equals("PENDING") ? null : ts(now), java.sql.Types.TIMESTAMP)
                        .addValue("by", result.equals("PENDING") ? null : by, java.sql.Types.OTHER)) == 1;
    }

    // ---------------------------------------------------------------- detection rules, events, alerts
    private static final String RULE_SELECT = """
            select code, label, description, source, match, measure, group_by, threshold, window_minutes, outside_from,
                   outside_to, severity, enabled, version from security_detection_rule""";

    private static Rule rule(ResultSet rs, int i) throws SQLException {
        return new Rule(rs.getString("code"), rs.getString("label"), rs.getString("description"),
                rs.getString("source"), rs.getString("match"), rs.getString("measure"), rs.getString("group_by"),
                rs.getInt("threshold"), rs.getInt("window_minutes"), nullableInt(rs, "outside_from"),
                nullableInt(rs, "outside_to"), rs.getString("severity"), rs.getBoolean("enabled"), rs.getLong("version"));
    }

    public List<Rule> rules() {
        return jdbc.query(RULE_SELECT + " order by sort_order", SecurityStore::rule);
    }

    public Optional<Rule> rule(String code) {
        return jdbc.query(RULE_SELECT + " where code = :c", new MapSqlParameterSource("c", code), SecurityStore::rule)
                .stream().findFirst();
    }

    public boolean updateRule(String code, long version, boolean enabled, int threshold, int windowMinutes, UUID by,
            Instant now) {
        return jdbc.update("""
                update security_detection_rule set enabled = :e, threshold = :t, window_minutes = :w,
                    updated_at = :now, updated_by = :by, version = version + 1
                where code = :c and version = :v""",
                new MapSqlParameterSource("c", code).addValue("v", version).addValue("e", enabled)
                        .addValue("t", threshold).addValue("w", windowMinutes).addValue("now", ts(now))
                        .addValue("by", by)) == 1;
    }

    public void insertEvent(UUID id, Instant at, String kind, UUID tenantId, UUID userId, String ip, String detail) {
        jdbc.update("""
                insert into security_event (id, at, kind, tenant_id, user_id, ip, detail)
                values (:id, :at, :k, :t, :u, :ip, :d)""",
                new MapSqlParameterSource("id", id).addValue("at", ts(at)).addValue("k", kind).addValue("t", tenantId)
                        .addValue("u", userId).addValue("ip", ip).addValue("d", detail));
    }

    public int purgeEventsBefore(Instant cutoff) {
        return jdbc.update("delete from security_event where at < :c", new MapSqlParameterSource("c", ts(cutoff)));
    }

    public long countEvents() {
        Long n = jdbc.queryForObject("select count(*) from security_event", new MapSqlParameterSource(), Long.class);
        return n == null ? 0 : n;
    }

    public Instant oldestEvent() {
        return jdbc.query("select min(at) as at from security_event", rs -> rs.next() ? at(rs, "at") : null);
    }

    /** Subjects with at least {@code threshold} events of {@code kind} since {@code since}, grouped by IP, user or business. */
    public List<Hit> eventHits(String kind, String groupBy, Instant since, int threshold) {
        String col = switch (groupBy) {
            case "IP" -> "ip";
            case "USER" -> "user_id";
            default -> "tenant_id";
        };
        return jdbc.query("select " + col + "::text as subject, max(tenant_id::text) as tenant, count(*) as hits"
                + " from security_event where kind = :k and at >= :since and " + col + " is not null"
                + " group by " + col + " having count(*) >= :th",
                new MapSqlParameterSource("k", kind).addValue("since", ts(since)).addValue("th", threshold),
                (rs, i) -> new Hit(rs.getString("subject"), rs.getString("tenant") == null ? null
                        : UUID.fromString(rs.getString("tenant")), rs.getLong("hits")));
    }

    /** Audit counts per person (and the number of different IPs), through the security-definer function. */
    public List<AuditHit> auditHits(List<String> actions, Instant since, Integer outsideFrom, Integer outsideTo) {
        return jdbc.query("""
                select tenant_id, user_id, hits, ips, last_ip
                from security_audit_hits(string_to_array(:a, ','), :since, cast(:f as int), cast(:t as int))""",
                new MapSqlParameterSource("a", String.join(",", actions)).addValue("since", ts(since))
                        .addValue("f", outsideFrom, java.sql.Types.INTEGER).addValue("t", outsideTo, java.sql.Types.INTEGER),
                (rs, i) -> new AuditHit(rs.getObject("tenant_id", UUID.class), rs.getObject("user_id", UUID.class),
                        rs.getLong("hits"), rs.getLong("ips"), rs.getString("last_ip")));
    }

    public record AuditHit(UUID tenantId, UUID userId, long hits, long ips, String lastIp) {
    }

    public boolean alertSince(String ruleCode, String subject, Instant since) {
        Integer n = jdbc.queryForObject("""
                select count(*) from security_alert where rule_code = :r and subject = :s and at >= :since""",
                new MapSqlParameterSource("r", ruleCode).addValue("s", subject).addValue("since", ts(since)),
                Integer.class);
        return n != null && n > 0;
    }

    public void insertAlert(UUID id, String ruleCode, String severity, Instant at, String subject, UUID tenantId,
            int hits, String detail) {
        jdbc.update("""
                insert into security_alert (id, rule_code, severity, at, subject, tenant_id, hits, detail)
                values (:id, :r, :sev, :at, :s, :t, :h, :d)""",
                new MapSqlParameterSource("id", id).addValue("r", ruleCode).addValue("sev", severity)
                        .addValue("at", ts(at)).addValue("s", subject).addValue("t", tenantId).addValue("h", hits)
                        .addValue("d", detail));
    }

    private static final String ALERT_SELECT = """
            select a.id, a.rule_code, r.label as rule_label, a.severity, a.at, a.subject, a.tenant_id, t.name as tenant_name,
                   a.hits, a.detail, a.status, a.handled_at, a.version
            from security_alert a join security_detection_rule r on r.code = a.rule_code
            left join tenant t on t.id = a.tenant_id""";

    private static Alert alert(ResultSet rs, int i) throws SQLException {
        return new Alert(rs.getObject("id", UUID.class), rs.getString("rule_code"), rs.getString("rule_label"),
                rs.getString("severity"), at(rs, "at"), rs.getString("subject"), rs.getObject("tenant_id", UUID.class),
                rs.getString("tenant_name"), rs.getInt("hits"), rs.getString("detail"), rs.getString("status"),
                at(rs, "handled_at"), rs.getLong("version"));
    }

    public List<Alert> alerts(String status, int limit) {
        List<String> where = new ArrayList<>();
        MapSqlParameterSource p = new MapSqlParameterSource("limit", limit);
        if (status != null && !status.isBlank()) {
            where.add("a.status = :status");
            p.addValue("status", status);
        }
        return jdbc.query(ALERT_SELECT + (where.isEmpty() ? "" : " where " + String.join(" and ", where))
                + " order by (a.status = 'RESOLVED'), a.at desc, a.id limit :limit", p, SecurityStore::alert);
    }

    public Optional<Alert> alert(UUID id) {
        return jdbc.query(ALERT_SELECT + " where a.id = :id", new MapSqlParameterSource("id", id), SecurityStore::alert)
                .stream().findFirst();
    }

    public boolean handleAlert(UUID id, String status, UUID by, Instant now) {
        return jdbc.update("""
                update security_alert set status = :s, handled_at = :now, handled_by = :by, version = version + 1
                where id = :id and status <> 'RESOLVED' and status <> :s""",
                new MapSqlParameterSource("id", id).addValue("s", status).addValue("now", ts(now))
                        .addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- overview counts
    public java.util.Map<String, Long> countBy(String sql, MapSqlParameterSource params) {
        java.util.Map<String, Long> m = new java.util.LinkedHashMap<>();
        jdbc.query(sql, params, rs -> {
            m.put(rs.getString(1), rs.getLong(2));
        });
        return m;
    }
}
