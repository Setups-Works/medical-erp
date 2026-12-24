package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** A business's email settings (one row, stored on first save): plain JDBC under the caller's RLS tenant. */
@Repository
public class EmailSettingStore {

    /** What is stored. Absent = email off, every kind allowed. */
    public record Setting(UUID id, boolean enabled, String senderName, String replyTo, boolean invoices,
            boolean reports, boolean alerts, long version, Instant updatedAt) {
    }

    private static final String SELECT = "select id, enabled, sender_name, reply_to, invoices_enabled, "
            + "reports_enabled, alerts_enabled, version, updated_at from email_setting where tenant_id = :t";

    private static final RowMapper<Setting> ROW = (rs, n) -> new Setting(rs.getObject("id", UUID.class),
            rs.getBoolean("enabled"), rs.getString("sender_name"), rs.getString("reply_to"),
            rs.getBoolean("invoices_enabled"), rs.getBoolean("reports_enabled"), rs.getBoolean("alerts_enabled"),
            rs.getLong("version"), rs.getTimestamp("updated_at").toInstant());

    private final NamedParameterJdbcTemplate jdbc;

    EmailSettingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Setting> find(UUID tenantId) {
        return jdbc.query(SELECT, new MapSqlParameterSource("t", tenantId), ROW).stream().findFirst();
    }

    /** First save: stored as version 1, so 0 always means "never saved". A concurrent first save hits the unique key. */
    public void insert(UUID tenantId, Setting s, UUID by, Instant now) {
        jdbc.update("""
                insert into email_setting (id, tenant_id, enabled, sender_name, reply_to, invoices_enabled,
                    reports_enabled, alerts_enabled, created_at, created_by, updated_at, updated_by, version)
                values (:id, :t, :enabled, :name, :reply, :inv, :rep, :alr, :now, :by, :now, :by, 1)""",
                params(tenantId, s, by, now).addValue("id", Uuids.v7()));
    }

    /** Changes the row only if it still has {@code version}; true when it did. */
    public boolean update(UUID tenantId, long version, Setting s, UUID by, Instant now) {
        return jdbc.update("""
                update email_setting set enabled = :enabled, sender_name = :name, reply_to = :reply,
                    invoices_enabled = :inv, reports_enabled = :rep, alerts_enabled = :alr, updated_at = :now,
                    updated_by = :by, version = version + 1
                where tenant_id = :t and version = :version""",
                params(tenantId, s, by, now).addValue("version", version)) == 1;
    }

    private static MapSqlParameterSource params(UUID tenantId, Setting s, UUID by, Instant now) {
        return new MapSqlParameterSource("t", tenantId).addValue("enabled", s.enabled())
                .addValue("name", s.senderName()).addValue("reply", s.replyTo()).addValue("inv", s.invoices())
                .addValue("rep", s.reports()).addValue("alr", s.alerts()).addValue("now", Timestamp.from(now))
                .addValue("by", by);
    }
}
