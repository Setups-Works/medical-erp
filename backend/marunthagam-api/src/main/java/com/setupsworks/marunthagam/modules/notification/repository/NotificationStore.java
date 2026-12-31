package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * One person's notifications: plain JDBC under the caller's RLS tenant. Every statement also names the tenant AND the
 * person, so nobody reads or changes another person's notifications even inside the same business.
 */
@Repository
public class NotificationStore {

    public record Row(UUID id, String kind, String severity, String title, String body, String link,
            Instant createdAt, Instant readAt) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("kind"),
            rs.getString("severity"), rs.getString("title"), rs.getString("body"), rs.getString("link"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant());

    private final NamedParameterJdbcTemplate jdbc;

    NotificationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean userExists(UUID tenantId, UUID userId) {
        Integer n = jdbc.queryForObject("select count(*) from app_user where tenant_id = :t and id = :u",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId), Integer.class);
        return n != null && n > 0;
    }

    public void insert(UUID id, UUID tenantId, UUID userId, String kind, String severity, String title, String body,
            String link, UUID by, Instant now) {
        jdbc.update("""
                insert into notification (id, tenant_id, user_id, kind, severity, title, body, link,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :t, :u, :kind, :severity, :title, :body, :link, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("u", userId)
                        .addValue("kind", kind).addValue("severity", severity).addValue("title", title)
                        .addValue("body", body).addValue("link", link).addValue("now", Timestamp.from(now))
                        .addValue("by", by));
    }

    public Page page(UUID tenantId, UUID userId, boolean unreadOnly, int limit, long offset) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("u", userId)
                .addValue("limit", limit).addValue("offset", offset);
        String where = "where tenant_id = :t and user_id = :u" + (unreadOnly ? " and read_at is null" : "");
        Long total = jdbc.queryForObject("select count(*) from notification " + where, p, Long.class);
        List<Row> rows = jdbc.query("select id, kind, severity, title, body, link, created_at, read_at "
                + "from notification " + where + " order by created_at desc, id desc limit :limit offset :offset",
                p, ROW);
        return new Page(rows, total == null ? 0 : total);
    }

    public long unreadCount(UUID tenantId, UUID userId) {
        Long n = jdbc.queryForObject("select count(*) from notification "
                + "where tenant_id = :t and user_id = :u and read_at is null",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId), Long.class);
        return n == null ? 0 : n;
    }

    /** True when the person has this notification (read or not). */
    public boolean exists(UUID tenantId, UUID userId, UUID id) {
        Integer n = jdbc.queryForObject("select count(*) from notification "
                + "where tenant_id = :t and user_id = :u and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("id", id), Integer.class);
        return n != null && n > 0;
    }

    /** Marks one read; already read changes nothing. Returns true when it was newly marked. */
    public boolean markRead(UUID tenantId, UUID userId, UUID id, Instant now) {
        return jdbc.update("""
                update notification set read_at = :now, updated_at = :now, updated_by = :u, version = version + 1
                where tenant_id = :t and user_id = :u and id = :id and read_at is null""",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("id", id)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    public int markAllRead(UUID tenantId, UUID userId, Instant now) {
        return jdbc.update("""
                update notification set read_at = :now, updated_at = :now, updated_by = :u, version = version + 1
                where tenant_id = :t and user_id = :u and read_at is null""",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("now", Timestamp.from(now)));
    }
}
