package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code accountant_access} and {@code accountant_view} over plain JDBC (PLT-27), under the caller's RLS tenant and filtered on {@code tenant_id} too. */
@Repository
public class AccountantAccessStore {

    /** One outside accountant: the access row joined with its invitation (name, email, link state) and, once accepted, the user. */
    public record Row(UUID id, UUID invitationId, String fullName, String email, String invitationStatus, Instant invitationExpiresAt, Instant sentAt, UUID userId, Instant acceptedAt, Instant accessEndsAt,
            String note, Instant revokedAt, Instant createdAt, long version, long views, Instant lastViewAt) {
    }

    public record View(UUID id, Instant at, String method, String path) {
    }

    private static final String SELECT = """
            select a.id, a.invitation_id, i.full_name, i.email, i.status as invitation_status, i.expires_at as invitation_expires_at, i.sent_at, i.accepted_user_id, i.accepted_at, a.access_ends_at, a.note,
                   a.revoked_at, a.created_at, a.version,
                   (select count(*) from accountant_view v where v.access_id = a.id) as views,
                   (select max(v.at) from accountant_view v where v.access_id = a.id) as last_view
              from accountant_access a join invitation i on i.id = a.invitation_id """;

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("invitation_id", UUID.class), rs.getString("full_name"), rs.getString("email"),
            rs.getString("invitation_status"), instant(rs.getTimestamp("invitation_expires_at")), instant(rs.getTimestamp("sent_at")), rs.getObject("accepted_user_id", UUID.class), instant(rs.getTimestamp("accepted_at")),
            rs.getTimestamp("access_ends_at").toInstant(), rs.getString("note"), instant(rs.getTimestamp("revoked_at")), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"), rs.getLong("views"),
            instant(rs.getTimestamp("last_view")));

    private final NamedParameterJdbcTemplate jdbc;

    AccountantAccessStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID tenantId, UUID id, UUID invitationId, Instant endsAt, String note, UUID by, Instant now) {
        jdbc.update("""
                insert into accountant_access (id, tenant_id, invitation_id, access_ends_at, note, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :inv, :ends, :note, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("inv", invitationId).addValue("ends", Timestamp.from(endsAt)).addValue("note", note).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " where a.tenant_id = :t and a.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public Optional<Row> findByEmail(UUID tenantId, String email) {
        return jdbc.query(SELECT + " where a.tenant_id = :t and i.email = :e and a.revoked_at is null order by a.created_at desc limit 1", new MapSqlParameterSource("t", tenantId).addValue("e", email), ROW).stream().findFirst();
    }

    public record Scope(String code, String description) {
    }

    /** What the accountant role may do (every view and export permission of books, GST and reports). */
    public List<Scope> scope(String role) {
        return jdbc.query("select p.code, p.description from role_permission rp join permission p on p.code = rp.permission_code where rp.role = :r order by p.code", new MapSqlParameterSource("r", role),
                (rs, n) -> new Scope(rs.getString("code"), rs.getString("description")));
    }

    public record Page(List<Row> rows, long total) {
    }

    public Page list(UUID tenantId, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("limit", limit).addValue("offset", offset);
        List<Row> rows = jdbc.query(SELECT + " where a.tenant_id = :t order by a.created_at desc, a.id limit :limit offset :offset", p, ROW);
        long total = jdbc.queryForObject("select count(*) from accountant_access where tenant_id = :t", p, Long.class);
        return new Page(rows, total);
    }

    /** Moves the last day; false when the version moved on. */
    public boolean extend(UUID tenantId, UUID id, long version, Instant endsAt, Instant now, UUID by) {
        return jdbc.update("update accountant_access set access_ends_at = :ends, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v and revoked_at is null",
                new MapSqlParameterSource("ends", Timestamp.from(endsAt)).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id).addValue("v", version)) == 1;
    }

    public boolean revoke(UUID tenantId, UUID id, long version, Instant now, UUID by) {
        return jdbc.update("update accountant_access set revoked_at = :now, revoked_by = :by, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v and revoked_at is null",
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id).addValue("v", version)) == 1;
    }

    public record ViewPage(List<View> rows, long total) {
    }

    public ViewPage views(UUID tenantId, UUID accessId, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("a", accessId).addValue("limit", limit).addValue("offset", offset);
        List<View> rows = jdbc.query("select id, at, method, path from accountant_view where tenant_id = :t and access_id = :a order by at desc, id limit :limit offset :offset", p,
                (rs, n) -> new View(rs.getObject("id", UUID.class), rs.getTimestamp("at").toInstant(), rs.getString("method"), rs.getString("path")));
        long total = jdbc.queryForObject("select count(*) from accountant_view where tenant_id = :t and access_id = :a", p, Long.class);
        return new ViewPage(rows, total);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
