package com.setupsworks.marunthagam.modules.notification.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** WhatsApp usage tables over plain JDBC (NTF-08), under the caller's RLS tenant and filtered on {@code tenant_id} too. */
@Repository
public class WhatsAppUsageStore {

    public record Template(UUID id, String name, String language, String category, String status, String rejectionReason, Instant updatedAt, long version, String body) {
    }

    public record LibraryEntry(String code, String area, String usedFor, String name, String category, String body, String values, String usedOn, boolean automatic, boolean cloudReady) {
    }

    public record Rate(String category, LocalDate effectiveFrom, BigDecimal rate) {
    }

    public record Cap(int monthlyMessages, BigDecimal monthlyCost, int alertPercent, long version) {
    }

    public record Used(long messages, BigDecimal cost) {
    }

    /** A grouped total: the key is a category, a branch name or a template name. */
    public record Total(String key, String label, long messages, long sent, BigDecimal cost) {
    }

    public record Message(UUID id, String branchName, String template, String category, String toMasked, String status, String reason, BigDecimal cost, Instant sentAt) {
    }

    public record MessagePage(List<Message> rows, long total) {
    }

    private static final RowMapper<Template> TEMPLATE = (rs, n) -> new Template(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("language"), rs.getString("category"), rs.getString("status"),
            rs.getString("rejection_reason"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"), rs.getString("body"));

    private final NamedParameterJdbcTemplate jdbc;

    WhatsAppUsageStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- templates

    public List<Template> templates(UUID tenantId) {
        return jdbc.query("select id, name, language, category, status, rejection_reason, updated_at, version, body from whatsapp_template where tenant_id = :t order by name, language", new MapSqlParameterSource("t", tenantId), TEMPLATE);
    }

    public Optional<Template> template(UUID tenantId, UUID id) {
        return jdbc.query("select id, name, language, category, status, rejection_reason, updated_at, version, body from whatsapp_template where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), TEMPLATE).stream().findFirst();
    }

    public Optional<String> categoryOf(UUID tenantId, String name) {
        return jdbc.queryForList("select category from whatsapp_template where tenant_id = :t and name = :n order by updated_at desc limit 1", new MapSqlParameterSource("t", tenantId).addValue("n", name), String.class).stream().findFirst();
    }

    /** The text a linked phone sends for this template, if the business has written it. */
    public Optional<String> bodyOf(UUID tenantId, String name) {
        return jdbc.queryForList("select body from whatsapp_template where tenant_id = :t and name = :n and body is not null order by language limit 1", new MapSqlParameterSource("t", tenantId).addValue("n", name), String.class).stream().findFirst();
    }

    /** False when the name and language are already taken. */
    public boolean insertTemplate(UUID tenantId, UUID id, String name, String language, String category, String status, String reason, String body, UUID by, Instant now) {
        return jdbc.update("""
                insert into whatsapp_template (id, tenant_id, name, language, category, status, rejection_reason, body, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :n, :l, :c, :s, :r, :body, :now, :by, :now, :by) on conflict (tenant_id, name, language) do nothing""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("n", name).addValue("l", language).addValue("c", category).addValue("s", status).addValue("r", reason).addValue("body", body).addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    public boolean updateTemplate(UUID tenantId, UUID id, long version, String category, String status, String reason, String body, Instant now, UUID by) {
        return jdbc.update("update whatsapp_template set category = :c, status = :s, rejection_reason = :r, body = :body, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v",
                new MapSqlParameterSource("c", category).addValue("s", status).addValue("r", reason).addValue("body", body).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id).addValue("v", version)) == 1;
    }

    public boolean deleteTemplate(UUID tenantId, UUID id) {
        return jdbc.update("delete from whatsapp_template where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id)) == 1;
    }

    // ---------------------------------------------------------------- the ready-made library

    public List<LibraryEntry> library() {
        return jdbc.query("select code, area, used_for, name, category, body, values_hint, used_on, automatic, cloud_ready from whatsapp_library_template order by sort_order", new MapSqlParameterSource(),
                (rs, n) -> new LibraryEntry(rs.getString("code"), rs.getString("area"), rs.getString("used_for"), rs.getString("name"), rs.getString("category"), rs.getString("body"), rs.getString("values_hint"),
                        rs.getString("used_on"), rs.getBoolean("automatic"), rs.getBoolean("cloud_ready")));
    }

    /** Writes the wording into a template the business already listed without any. Never overwrites their own. */
    public boolean fillBody(UUID tenantId, String name, String body, Instant now, UUID by) {
        return jdbc.update("update whatsapp_template set body = :body, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and name = :n and body is null",
                new MapSqlParameterSource("body", body).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("n", name)) > 0;
    }

    public boolean sendsByLinkedPhone(UUID tenantId) {
        return !jdbc.queryForList("select 1 from whatsapp_channel where tenant_id = :t and provider = 'LINKED_DEVICE'", new MapSqlParameterSource("t", tenantId), Integer.class).isEmpty();
    }

    // ---------------------------------------------------------------- rates and cap

    public List<Rate> rates(UUID tenantId) {
        return jdbc.query("select category, effective_from, rate from whatsapp_rate where tenant_id = :t order by category, effective_from desc", new MapSqlParameterSource("t", tenantId),
                (rs, n) -> new Rate(rs.getString("category"), rs.getDate("effective_from").toLocalDate(), rs.getBigDecimal("rate")));
    }

    /** The rate in force on {@code day}: the latest row not after it. */
    public Optional<BigDecimal> rateOn(UUID tenantId, String category, LocalDate day) {
        return jdbc.queryForList("select rate from whatsapp_rate where tenant_id = :t and category = :c and effective_from <= :d order by effective_from desc limit 1",
                new MapSqlParameterSource("t", tenantId).addValue("c", category).addValue("d", java.sql.Date.valueOf(day)), BigDecimal.class).stream().findFirst();
    }

    public void putRate(UUID tenantId, String category, LocalDate from, BigDecimal rate, UUID by, Instant now) {
        jdbc.update("""
                insert into whatsapp_rate (tenant_id, category, effective_from, rate, created_at, created_by) values (:t, :c, :d, :r, :now, :by)
                on conflict (tenant_id, category, effective_from) do update set rate = excluded.rate, created_by = excluded.created_by""",
                new MapSqlParameterSource("t", tenantId).addValue("c", category).addValue("d", java.sql.Date.valueOf(from)).addValue("r", rate).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public Optional<Cap> cap(UUID tenantId) {
        return jdbc.query("select monthly_messages, monthly_cost, alert_percent, version from whatsapp_cap where tenant_id = :t", new MapSqlParameterSource("t", tenantId),
                (rs, n) -> new Cap(rs.getInt("monthly_messages"), rs.getBigDecimal("monthly_cost"), rs.getInt("alert_percent"), rs.getLong("version"))).stream().findFirst();
    }

    public void insertCap(UUID tenantId, int messages, BigDecimal cost, int alert, UUID by, Instant now) {
        jdbc.update("insert into whatsapp_cap (tenant_id, monthly_messages, monthly_cost, alert_percent, updated_at, updated_by) values (:t, :m, :c, :a, :now, :by)",
                new MapSqlParameterSource("t", tenantId).addValue("m", messages).addValue("c", cost).addValue("a", alert).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public boolean updateCap(UUID tenantId, long version, int messages, BigDecimal cost, int alert, UUID by, Instant now) {
        return jdbc.update("update whatsapp_cap set monthly_messages = :m, monthly_cost = :c, alert_percent = :a, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and version = :v",
                new MapSqlParameterSource("m", messages).addValue("c", cost).addValue("a", alert).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("v", version)) == 1;
    }

    /** True when this is the first alert of the level for the month. */
    public boolean firstAlert(UUID tenantId, LocalDate month, String level, Instant now) {
        return jdbc.update("insert into whatsapp_cap_alert (tenant_id, month, level, at) values (:t, :m, :l, :now) on conflict do nothing",
                new MapSqlParameterSource("t", tenantId).addValue("m", java.sql.Date.valueOf(month)).addValue("l", level).addValue("now", Timestamp.from(now))) == 1;
    }

    // ---------------------------------------------------------------- messages

    public void insertMessage(UUID tenantId, UUID id, UUID branchId, String template, String category, String toMasked, String status, String reason, BigDecimal cost, Instant at) {
        jdbc.update("insert into whatsapp_message (id, tenant_id, branch_id, template_name, category, to_masked, status, reason, cost, sent_at) values (:id, :t, :b, :tpl, :c, :to, :s, :r, :cost, :at)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("b", branchId).addValue("tpl", template).addValue("c", category).addValue("to", toMasked).addValue("s", status).addValue("r", reason).addValue("cost", cost).addValue("at", Timestamp.from(at)));
    }

    public Used used(UUID tenantId, Instant from, Instant to) {
        return jdbc.queryForObject("select count(*) filter (where status = 'SENT') as n, coalesce(sum(cost), 0) as c from whatsapp_message where tenant_id = :t and sent_at >= :f and sent_at < :to",
                new MapSqlParameterSource("t", tenantId).addValue("f", Timestamp.from(from)).addValue("to", Timestamp.from(to)), (rs, n) -> new Used(rs.getLong("n"), rs.getBigDecimal("c")));
    }

    public List<Total> byCategory(UUID tenantId, Instant from, Instant to) {
        return totals("m.category", "m.category", "m.category", tenantId, from, to);
    }

    public List<Total> byTemplate(UUID tenantId, Instant from, Instant to) {
        return totals("m.template_name", "m.template_name", "m.template_name", tenantId, from, to);
    }

    public List<Total> byBranch(UUID tenantId, Instant from, Instant to) {
        return totals("coalesce(cast(m.branch_id as text), '')", "coalesce(b.name, '')", "coalesce(b.name, '')", tenantId, from, to);
    }

    private List<Total> totals(String key, String label, String group, UUID tenantId, Instant from, Instant to) {
        return jdbc.query("select " + key + " as k, " + label + " as l, count(*) as n, count(*) filter (where m.status = 'SENT') as sent, coalesce(sum(m.cost), 0) as c from whatsapp_message m left join branch b on b.id = m.branch_id and b.tenant_id = m.tenant_id "
                + "where m.tenant_id = :t and m.sent_at >= :f and m.sent_at < :to group by " + key + ", " + group + " order by c desc, n desc, k",
                new MapSqlParameterSource("t", tenantId).addValue("f", Timestamp.from(from)).addValue("to", Timestamp.from(to)),
                (rs, n) -> new Total(rs.getString("k"), rs.getString("l"), rs.getLong("n"), rs.getLong("sent"), rs.getBigDecimal("c")));
    }

    public MessagePage messages(UUID tenantId, Instant from, Instant to, String status, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("f", Timestamp.from(from)).addValue("to", Timestamp.from(to)).addValue("s", status).addValue("limit", limit).addValue("offset", offset);
        String where = " where m.tenant_id = :t and m.sent_at >= :f and m.sent_at < :to and (cast(:s as text) is null or m.status = :s)";
        List<Message> rows = jdbc.query("select m.id, b.name as branch_name, m.template_name, m.category, m.to_masked, m.status, m.reason, m.cost, m.sent_at from whatsapp_message m left join branch b on b.id = m.branch_id and b.tenant_id = m.tenant_id"
                + where + " order by m.sent_at desc, m.id limit :limit offset :offset", p,
                (rs, n) -> new Message(rs.getObject("id", UUID.class), rs.getString("branch_name"), rs.getString("template_name"), rs.getString("category"), rs.getString("to_masked"), rs.getString("status"), rs.getString("reason"), rs.getBigDecimal("cost"), rs.getTimestamp("sent_at").toInstant()));
        long total = jdbc.queryForObject("select count(*) from whatsapp_message m" + where, p, Long.class);
        return new MessagePage(rows, total);
    }
}
