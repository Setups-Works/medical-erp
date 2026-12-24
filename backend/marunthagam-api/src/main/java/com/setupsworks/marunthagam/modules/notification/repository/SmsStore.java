package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** A business's SMS registration, templates and recent results (NTF-04): plain JDBC under RLS; every statement names the tenant. */
@Repository
public class SmsStore {

    public record Setting(UUID id, boolean enabled, String senderId, String entityId, Instant lastSentAt, String lastStatus, String lastError, long version) {
    }

    public record Template(UUID id, String purpose, String name, String dltTemplateId, String category, String body, boolean active, long version) {
    }

    public record LogRow(UUID id, String purpose, String sentTo, String status, String error, Instant createdAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SmsStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    public record OptionRow(String code, String label) {
    }

    /** A platform option list ({@code lookup_option}), active options in display order. */
    public List<OptionRow> options(String list) {
        return jdbc.query("select code, label from lookup_option where list_code = :l and active order by sort_order", new MapSqlParameterSource("l", list), (rs, n) -> new OptionRow(rs.getString(1), rs.getString(2)));
    }

    public Optional<Setting> setting(UUID tenantId) {
        return jdbc.query("select id, enabled, sender_id, entity_id, last_sent_at, last_status, last_error, version from sms_setting where tenant_id = :t", t(tenantId),
                (rs, n) -> new Setting(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), rs.getLong(8))).stream().findFirst();
    }

    public void insertSetting(UUID tenantId, boolean enabled, String senderId, String entityId, UUID by, Instant now) {
        jdbc.update("insert into sms_setting (id, tenant_id, enabled, sender_id, entity_id, created_at, created_by, updated_at, updated_by, version) values (:id, :t, :enabled, :sender, :entity, :now, :by, :now, :by, 1)",
                t(tenantId).addValue("id", Uuids.v7()).addValue("enabled", enabled).addValue("sender", senderId).addValue("entity", entityId).addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER));
    }

    public boolean updateSetting(UUID tenantId, long version, boolean enabled, String senderId, String entityId, UUID by, Instant now) {
        return jdbc.update("update sms_setting set enabled = :enabled, sender_id = :sender, entity_id = :entity, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and version = :version",
                t(tenantId).addValue("enabled", enabled).addValue("sender", senderId).addValue("entity", entityId).addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER).addValue("version", version)) == 1;
    }

    /** The last result, kept on the setting row (created disabled when the business has none yet). */
    public void recordResult(UUID tenantId, String status, String error, Instant now) {
        jdbc.update("update sms_setting set last_sent_at = :now, last_status = :status, last_error = :error where tenant_id = :t", t(tenantId).addValue("now", Timestamp.from(now)).addValue("status", status).addValue("error", error, java.sql.Types.VARCHAR));
    }

    public void addLog(UUID tenantId, String purpose, UUID templateId, String sentTo, String status, String error, Instant now) {
        jdbc.update("insert into sms_log (id, tenant_id, purpose, template_id, sent_to, status, error, created_at) values (:id, :t, :purpose, :template, :to, :status, :error, :now)",
                t(tenantId).addValue("id", Uuids.v7()).addValue("purpose", purpose).addValue("template", templateId, java.sql.Types.OTHER).addValue("to", sentTo).addValue("status", status).addValue("error", error, java.sql.Types.VARCHAR).addValue("now", Timestamp.from(now)));
    }

    public List<LogRow> recent(UUID tenantId, int limit) {
        return jdbc.query("select id, purpose, sent_to, status, error, created_at from sms_log where tenant_id = :t order by created_at desc, id desc limit :n", t(tenantId).addValue("n", limit),
                (rs, n) -> new LogRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()));
    }

    public List<Template> templates(UUID tenantId) {
        return jdbc.query("select id, purpose, name, dlt_template_id, category, body, active, version from sms_template where tenant_id = :t order by active desc, purpose, name, id", t(tenantId), (rs, n) -> template(rs));
    }

    public Optional<Template> template(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query("select id, purpose, name, dlt_template_id, category, body, active, version from sms_template where tenant_id = :t and id = :id" + (lock ? " for update" : ""), t(tenantId).addValue("id", id), (rs, n) -> template(rs)).stream().findFirst();
    }

    public Optional<Template> liveTemplate(UUID tenantId, String purpose) {
        return jdbc.query("select id, purpose, name, dlt_template_id, category, body, active, version from sms_template where tenant_id = :t and purpose = :p and active", t(tenantId).addValue("p", purpose), (rs, n) -> template(rs)).stream().findFirst();
    }

    private static Template template(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Template(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getLong(8));
    }

    /** False when the DLT id is already registered or the purpose already has a live template. */
    public boolean insertTemplate(UUID tenantId, UUID id, String purpose, String name, String dltId, String category, String body, boolean active, UUID by, Instant now) {
        return jdbc.update("""
                insert into sms_template (id, tenant_id, purpose, name, dlt_template_id, category, body, active, created_at, created_by, updated_at, updated_by, version)
                values (:id, :t, :purpose, :name, :dlt, :category, :body, :active, :now, :by, :now, :by, 0) on conflict do nothing""",
                t(tenantId).addValue("id", id).addValue("purpose", purpose).addValue("name", name).addValue("dlt", dltId).addValue("category", category).addValue("body", body).addValue("active", active)
                        .addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER)) == 1;
    }

    public boolean updateTemplate(UUID tenantId, UUID id, long version, String purpose, String name, String dltId, String category, String body, boolean active, UUID by, Instant now) {
        try {
            return jdbc.update("""
                    update sms_template set purpose = :purpose, name = :name, dlt_template_id = :dlt, category = :category, body = :body, active = :active, updated_at = :now, updated_by = :by, version = version + 1
                     where tenant_id = :t and id = :id and version = :version""",
                    t(tenantId).addValue("id", id).addValue("version", version).addValue("purpose", purpose).addValue("name", name).addValue("dlt", dltId).addValue("category", category).addValue("body", body).addValue("active", active)
                            .addValue("now", Timestamp.from(now)).addValue("by", by, java.sql.Types.OTHER)) == 1;
        } catch (org.springframework.dao.DuplicateKeyException e) {
            return false;
        }
    }
}
