package com.setupsworks.marunthagam.modules.reporting.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code owner_digest} and its log over plain JDBC (NTF-07), under the caller's RLS tenant and filtered on {@code tenant_id} too. The scheduler reads across tenants as the system. */
@Repository
public class OwnerDigestStore {

    public record Section(String code, String label) {
    }

    /** JSON arrays are as stored. */
    public record Setting(boolean enabled, int sendHour, String sections, boolean viaEmail, String emailTo, boolean viaWhatsapp, String whatsappTo, LocalDate lastSentFor, Instant updatedAt, UUID updatedBy, long version) {
    }

    public record Run(UUID id, LocalDate day, String trigger, String channel, String toMasked, String status, String message, Instant at) {
    }

    public record RunPage(List<Run> rows, long total) {
    }

    public record Due(UUID tenantId, UUID userId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    OwnerDigestStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Section> sections() {
        return jdbc.query("select code, label from owner_digest_section order by sort_order", (rs, n) -> new Section(rs.getString("code"), rs.getString("label")));
    }

    public Optional<Setting> find(UUID tenantId) {
        return jdbc.query("select enabled, send_hour, sections::text as sections, via_email, email_to::text as email_to, via_whatsapp, whatsapp_to::text as whatsapp_to, last_sent_for, updated_at, updated_by, version from owner_digest where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), (rs, n) -> new Setting(rs.getBoolean("enabled"), rs.getInt("send_hour"), rs.getString("sections"), rs.getBoolean("via_email"), rs.getString("email_to"), rs.getBoolean("via_whatsapp"),
                        rs.getString("whatsapp_to"), rs.getDate("last_sent_for") == null ? null : rs.getDate("last_sent_for").toLocalDate(), rs.getTimestamp("updated_at").toInstant(), rs.getObject("updated_by", UUID.class), rs.getLong("version"))).stream().findFirst();
    }

    public void insert(UUID tenantId, boolean enabled, int hour, String sections, boolean viaEmail, String emailTo, boolean viaWhatsapp, String whatsappTo, UUID by, Instant now) {
        jdbc.update("""
                insert into owner_digest (tenant_id, enabled, send_hour, sections, via_email, email_to, via_whatsapp, whatsapp_to, updated_at, updated_by)
                values (:t, :enabled, :hour, cast(:sections as jsonb), :ve, cast(:email as jsonb), :vw, cast(:wa as jsonb), :now, :by)""",
                new MapSqlParameterSource("t", tenantId).addValue("enabled", enabled).addValue("hour", hour).addValue("sections", sections).addValue("ve", viaEmail).addValue("email", emailTo).addValue("vw", viaWhatsapp).addValue("wa", whatsappTo)
                        .addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    /** False when the version moved on. */
    public boolean update(UUID tenantId, long version, boolean enabled, int hour, String sections, boolean viaEmail, String emailTo, boolean viaWhatsapp, String whatsappTo, UUID by, Instant now) {
        return jdbc.update("""
                update owner_digest set enabled = :enabled, send_hour = :hour, sections = cast(:sections as jsonb), via_email = :ve, email_to = cast(:email as jsonb), via_whatsapp = :vw, whatsapp_to = cast(:wa as jsonb),
                       updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and version = :v""",
                new MapSqlParameterSource("t", tenantId).addValue("v", version).addValue("enabled", enabled).addValue("hour", hour).addValue("sections", sections).addValue("ve", viaEmail).addValue("email", emailTo).addValue("vw", viaWhatsapp)
                        .addValue("wa", whatsappTo).addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    /** Takes today's scheduled send for the business: true for the first caller only, so a day's digest goes once. */
    public boolean claim(UUID tenantId, LocalDate day) {
        return jdbc.update("update owner_digest set last_sent_for = :d where tenant_id = :t and enabled and (last_sent_for is null or last_sent_for < :d)",
                new MapSqlParameterSource("t", tenantId).addValue("d", java.sql.Date.valueOf(day))) == 1;
    }

    public void disable(UUID tenantId) {
        jdbc.update("update owner_digest set enabled = false, version = version + 1 where tenant_id = :t", new MapSqlParameterSource("t", tenantId));
    }

    /** Across tenants (call as the system): businesses whose hour has come today and whose digest has not gone. */
    public List<Due> due(LocalDate day, int hour, int limit) {
        return jdbc.query("select tenant_id, updated_by from owner_digest where enabled and send_hour <= :h and (last_sent_for is null or last_sent_for < :d) order by send_hour limit :limit",
                new MapSqlParameterSource("h", hour).addValue("d", java.sql.Date.valueOf(day)).addValue("limit", limit), (rs, n) -> new Due(rs.getObject("tenant_id", UUID.class), rs.getObject("updated_by", UUID.class)));
    }

    public void insertRun(UUID tenantId, UUID id, LocalDate day, String trigger, String channel, String toMasked, String status, String message, Instant at) {
        jdbc.update("insert into owner_digest_run (id, tenant_id, day, trigger, channel, to_masked, status, message, at) values (:id, :t, :d, :tr, :c, :to, :s, :m, :at)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("d", java.sql.Date.valueOf(day)).addValue("tr", trigger).addValue("c", channel).addValue("to", toMasked).addValue("s", status)
                        .addValue("m", message == null ? null : message.substring(0, Math.min(200, message.length()))).addValue("at", Timestamp.from(at)));
    }

    public RunPage runs(UUID tenantId, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("limit", limit).addValue("offset", offset);
        List<Run> rows = jdbc.query("select id, day, trigger, channel, to_masked, status, message, at from owner_digest_run where tenant_id = :t order by at desc, id limit :limit offset :offset", p,
                (rs, n) -> new Run(rs.getObject("id", UUID.class), rs.getDate("day").toLocalDate(), rs.getString("trigger"), rs.getString("channel"), rs.getString("to_masked"), rs.getString("status"), rs.getString("message"), rs.getTimestamp("at").toInstant()));
        long total = jdbc.queryForObject("select count(*) from owner_digest_run where tenant_id = :t", p, Long.class);
        return new RunPage(rows, total);
    }
}
