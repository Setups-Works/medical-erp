package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Privileged access (SEC-06): switches, gated actions, hardware keys, elevations, two-person approvals, break-glass. */
@Repository
public class PrivilegedStore {

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedSetting")

    public record Setting(String code, String label, int value, String unit, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedAction")

    public record Action(String code, String label, String permissionCode, boolean destructive, boolean elevationRequired,
            boolean twoPerson, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedKey")

    public record Key(UUID id, UUID userId, String staffName, String label, Instant createdAt, Instant lastUsedAt,
            Instant revokedAt, long version) {
    }

    /** What sign-in needs to check a key: never sent to a browser. */
    public record KeyMaterial(UUID id, UUID userId, byte[] credentialId, byte[] publicKey, long signCount) {
    }

    public record Challenge(UUID id, UUID userId, String kind, byte[] challenge, Instant expiresAt, Instant usedAt) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedElevation")

    public record Elevation(UUID id, UUID requestedBy, String requestedByName, String actionCode, String actionLabel,
            String reason, int minutes, String status, Instant requestedAt, UUID decidedBy, String decidedByName,
            Instant decidedAt, String decisionNote, Instant startsAt, Instant expiresAt, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedApproval")

    public record Approval(UUID id, UUID requestedBy, String requestedByName, String actionCode, String actionLabel,
            UUID subjectId, String subjectLabel, String reason, String status, Instant requestedAt, UUID decidedBy,
            String decidedByName, Instant decidedAt, String decisionNote, Instant validUntil, Instant usedAt, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "BreakGlassEvent")

    public record BreakGlassEvent(UUID id, UUID userId, String staffName, Instant at, String ip, String reason,
            Instant expiresAt, UUID reviewedBy, String reviewedByName, Instant reviewedAt, String reviewNote, long version) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedStaff")

    public record StaffRow(UUID id, String email, String fullName, boolean active, boolean breakGlass, Instant lastLoginAt,
            long keys) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PrivilegedStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant at(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static UUID uuid(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, UUID.class);
    }

    // ---------------------------------------------------------------- settings and gated actions
    public List<Setting> settings() {
        return jdbc.query("select code, label, int_value, unit, version from privileged_setting order by code",
                (rs, i) -> new Setting(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getLong(5)));
    }

    public Optional<Setting> setting(String code) {
        return settings().stream().filter(s -> s.code().equals(code)).findFirst();
    }

    public boolean updateSetting(String code, long version, int value, UUID by, Instant now) {
        return jdbc.update("""
                update privileged_setting set int_value = :v, updated_at = :now, updated_by = :by, version = version + 1
                where code = :c and version = :ver""",
                new MapSqlParameterSource("v", value).addValue("now", ts(now)).addValue("by", by).addValue("c", code)
                        .addValue("ver", version)) == 1;
    }

    private static Action action(ResultSet rs, int i) throws SQLException {
        return new Action(rs.getString("code"), rs.getString("label"), rs.getString("permission_code"),
                rs.getBoolean("destructive"), rs.getBoolean("elevation_required"), rs.getBoolean("two_person"),
                rs.getLong("version"));
    }

    public List<Action> actions() {
        return jdbc.query("select * from privileged_action order by sort_order", PrivilegedStore::action);
    }

    public Optional<Action> action(String code) {
        return jdbc.query("select * from privileged_action where code = :c", new MapSqlParameterSource("c", code),
                PrivilegedStore::action).stream().findFirst();
    }

    public boolean updateAction(String code, long version, boolean elevationRequired, boolean twoPerson, UUID by,
            Instant now) {
        return jdbc.update("""
                update privileged_action set elevation_required = :e, two_person = :t, updated_at = :now, updated_by = :by,
                       version = version + 1
                where code = :c and version = :ver""",
                new MapSqlParameterSource("e", elevationRequired).addValue("t", twoPerson).addValue("now", ts(now))
                        .addValue("by", by).addValue("c", code).addValue("ver", version)) == 1;
    }

    // ---------------------------------------------------------------- staff and keys
    public List<StaffRow> staff() {
        return jdbc.query("""
                select u.id, u.email, u.full_name, u.active, u.break_glass, u.last_login_at,
                       (select count(*) from platform_security_key k where k.user_id = u.id and k.revoked_at is null) as keys
                from platform_user u order by u.break_glass, lower(u.full_name)""",
                (rs, i) -> new StaffRow(uuid(rs, "id"), rs.getString("email"), rs.getString("full_name"),
                        rs.getBoolean("active"), rs.getBoolean("break_glass"), at(rs, "last_login_at"), rs.getLong("keys")));
    }

    public boolean breakGlass(UUID userId) {
        Boolean b = jdbc.queryForObject("select break_glass from platform_user where id = :id",
                new MapSqlParameterSource("id", userId), Boolean.class);
        return Boolean.TRUE.equals(b);
    }

    public void setBreakGlass(UUID userId, boolean value) {
        jdbc.update("update platform_user set break_glass = :b where id = :id",
                new MapSqlParameterSource("b", value).addValue("id", userId));
    }

    public boolean setActive(UUID userId, boolean active, Instant now) {
        return jdbc.update("update platform_user set active = :a, updated_at = :now, version = version + 1 where id = :id",
                new MapSqlParameterSource("a", active).addValue("now", ts(now)).addValue("id", userId)) == 1;
    }

    public void grantAllPermissions(UUID userId) {
        jdbc.update("""
                insert into platform_user_permission (user_id, permission_code)
                select :u, code from platform_permission on conflict do nothing""", new MapSqlParameterSource("u", userId));
    }

    public List<Key> keys(UUID userId) {
        return jdbc.query("""
                select k.id, k.user_id, u.full_name, k.label, k.created_at, k.last_used_at, k.revoked_at, k.version
                from platform_security_key k join platform_user u on u.id = k.user_id
                where (cast(:u as uuid) is null or k.user_id = :u) and k.revoked_at is null
                order by lower(u.full_name), k.created_at""",
                new MapSqlParameterSource("u", userId),
                (rs, i) -> new Key(uuid(rs, "id"), uuid(rs, "user_id"), rs.getString("full_name"), rs.getString("label"),
                        at(rs, "created_at"), at(rs, "last_used_at"), at(rs, "revoked_at"), rs.getLong("version")));
    }

    public Optional<Key> key(UUID id) {
        return jdbc.query("""
                select k.id, k.user_id, u.full_name, k.label, k.created_at, k.last_used_at, k.revoked_at, k.version
                from platform_security_key k join platform_user u on u.id = k.user_id where k.id = :id""",
                new MapSqlParameterSource("id", id),
                (rs, i) -> new Key(uuid(rs, "id"), uuid(rs, "user_id"), rs.getString("full_name"), rs.getString("label"),
                        at(rs, "created_at"), at(rs, "last_used_at"), at(rs, "revoked_at"), rs.getLong("version")))
                .stream().findFirst();
    }

    public List<KeyMaterial> keyMaterial(UUID userId) {
        return jdbc.query("""
                select id, user_id, credential_id, public_key, sign_count from platform_security_key
                where user_id = :u and revoked_at is null order by created_at""", new MapSqlParameterSource("u", userId),
                (rs, i) -> new KeyMaterial(uuid(rs, "id"), uuid(rs, "user_id"), rs.getBytes("credential_id"),
                        rs.getBytes("public_key"), rs.getLong("sign_count")));
    }

    public Optional<KeyMaterial> keyMaterialByCredential(UUID userId, byte[] credentialId) {
        return keyMaterial(userId).stream().filter(k -> java.util.Arrays.equals(k.credentialId(), credentialId)).findFirst();
    }

    public List<String> allPermissionCodes() {
        return jdbc.getJdbcOperations().queryForList("select code from platform_permission order by code", String.class);
    }

    public boolean credentialExists(byte[] credentialId) {
        Integer n = jdbc.queryForObject("select count(*) from platform_security_key where credential_id = :c",
                new MapSqlParameterSource("c", credentialId), Integer.class);
        return n != null && n > 0;
    }

    public void insertKey(UUID id, UUID userId, byte[] credentialId, byte[] publicKey, long signCount, String label, Instant now) {
        jdbc.update("""
                insert into platform_security_key (id, user_id, credential_id, public_key, sign_count, label, created_at)
                values (:id, :u, :c, :p, :n, :l, :now)""",
                new MapSqlParameterSource("id", id).addValue("u", userId).addValue("c", credentialId)
                        .addValue("p", publicKey).addValue("n", signCount).addValue("l", label).addValue("now", ts(now)));
    }

    public boolean touchKey(UUID id, long signCount, Instant now) {
        return jdbc.update("update platform_security_key set sign_count = :n, last_used_at = :now, version = version + 1 where id = :id",
                new MapSqlParameterSource("n", signCount).addValue("now", ts(now)).addValue("id", id)) == 1;
    }

    public boolean revokeKey(UUID id, UUID by, Instant now) {
        return jdbc.update("""
                update platform_security_key set revoked_at = :now, revoked_by = :by, version = version + 1
                where id = :id and revoked_at is null""",
                new MapSqlParameterSource("now", ts(now)).addValue("by", by).addValue("id", id)) == 1;
    }

    public void insertChallenge(UUID id, UUID userId, String kind, byte[] challenge, Instant expiresAt) {
        jdbc.update("""
                insert into platform_mfa_challenge (id, user_id, kind, challenge, expires_at) values (:id, :u, :k, :c, :e)""",
                new MapSqlParameterSource("id", id).addValue("u", userId).addValue("k", kind).addValue("c", challenge)
                        .addValue("e", ts(expiresAt)));
        // A challenge is useless once expired; keep the table small.
        jdbc.update("delete from platform_mfa_challenge where expires_at < :cut",
                new MapSqlParameterSource("cut", ts(expiresAt.minusSeconds(86400))));
    }

    public Optional<Challenge> challenge(UUID id) {
        return jdbc.query("select id, user_id, kind, challenge, expires_at, used_at from platform_mfa_challenge where id = :id",
                new MapSqlParameterSource("id", id),
                (rs, i) -> new Challenge(uuid(rs, "id"), uuid(rs, "user_id"), rs.getString("kind"), rs.getBytes("challenge"),
                        at(rs, "expires_at"), at(rs, "used_at"))).stream().findFirst();
    }

    /** One use only: true when this call is the one that used it. */
    public boolean useChallenge(UUID id, Instant now) {
        return jdbc.update("update platform_mfa_challenge set used_at = :now where id = :id and used_at is null",
                new MapSqlParameterSource("now", ts(now)).addValue("id", id)) == 1;
    }

    // ---------------------------------------------------------------- elevations
    private static final String ELEVATION_SELECT = """
            select e.id, e.requested_by, ru.full_name as requested_by_name, e.action_code, a.label as action_label,
                   e.reason, e.minutes, e.status, e.requested_at, e.decided_by, du.full_name as decided_by_name,
                   e.decided_at, e.decision_note, e.starts_at, e.expires_at, e.version
            from privileged_elevation e
            join privileged_action a on a.code = e.action_code
            join platform_user ru on ru.id = e.requested_by
            left join platform_user du on du.id = e.decided_by""";

    private static Elevation elevation(ResultSet rs, int i) throws SQLException {
        return new Elevation(uuid(rs, "id"), uuid(rs, "requested_by"), rs.getString("requested_by_name"),
                rs.getString("action_code"), rs.getString("action_label"), rs.getString("reason"), rs.getInt("minutes"),
                rs.getString("status"), at(rs, "requested_at"), uuid(rs, "decided_by"), rs.getString("decided_by_name"),
                at(rs, "decided_at"), rs.getString("decision_note"), at(rs, "starts_at"), at(rs, "expires_at"),
                rs.getLong("version"));
    }

    public List<Elevation> elevations(String status, UUID requestedBy, int limit) {
        return jdbc.query(ELEVATION_SELECT + """
                \s
                 where (:s = '' or e.status = :s) and (cast(:u as uuid) is null or e.requested_by = :u)
                 order by (e.status = 'PENDING') desc, e.requested_at desc, e.id desc limit :limit""",
                new MapSqlParameterSource("s", status == null ? "" : status).addValue("u", requestedBy).addValue("limit", limit),
                PrivilegedStore::elevation);
    }

    public Optional<Elevation> elevation(UUID id) {
        return jdbc.query(ELEVATION_SELECT + " where e.id = :id", new MapSqlParameterSource("id", id),
                PrivilegedStore::elevation).stream().findFirst();
    }

    public int pendingElevationOf(UUID userId, String actionCode) {
        Integer n = jdbc.queryForObject("""
                select count(*) from privileged_elevation where requested_by = :u and action_code = :a and status = 'PENDING'""",
                new MapSqlParameterSource("u", userId).addValue("a", actionCode), Integer.class);
        return n == null ? 0 : n;
    }

    public void insertElevation(UUID id, UUID by, String actionCode, String reason, int minutes, Instant now) {
        jdbc.update("""
                insert into privileged_elevation (id, requested_by, action_code, reason, minutes, requested_at)
                values (:id, :by, :a, :r, :m, :now)""",
                new MapSqlParameterSource("id", id).addValue("by", by).addValue("a", actionCode).addValue("r", reason)
                        .addValue("m", minutes).addValue("now", ts(now)));
    }

    public boolean approveElevation(UUID id, long version, UUID by, String note, Instant start, Instant end, Instant now) {
        return jdbc.update("""
                update privileged_elevation set status = 'APPROVED', decided_by = :by, decided_at = :now, decision_note = :n,
                       starts_at = :s, expires_at = :e, version = version + 1
                where id = :id and version = :ver and status = 'PENDING'""",
                new MapSqlParameterSource("by", by).addValue("now", ts(now)).addValue("n", note).addValue("s", ts(start))
                        .addValue("e", ts(end)).addValue("id", id).addValue("ver", version)) == 1;
    }

    public boolean denyElevation(UUID id, long version, UUID by, String note, Instant now) {
        return jdbc.update("""
                update privileged_elevation set status = 'DENIED', decided_by = :by, decided_at = :now, decision_note = :n,
                       version = version + 1
                where id = :id and version = :ver and status = 'PENDING'""",
                new MapSqlParameterSource("by", by).addValue("now", ts(now)).addValue("n", note).addValue("id", id)
                        .addValue("ver", version)) == 1;
    }

    public boolean cancelElevation(UUID id, long version, Instant now) {
        return jdbc.update("""
                update privileged_elevation set status = 'CANCELLED', decided_at = :now, version = version + 1
                where id = :id and version = :ver and status = 'PENDING'""",
                new MapSqlParameterSource("now", ts(now)).addValue("id", id).addValue("ver", version)) == 1;
    }

    /** Ends an approved elevation now (the window is cut to the present). */
    public boolean revokeElevation(UUID id, long version, UUID by, Instant now) {
        return jdbc.update("""
                update privileged_elevation set status = 'REVOKED', revoked_by = :by, expires_at = greatest(starts_at + interval '1 second', :now),
                       version = version + 1
                where id = :id and version = :ver and status = 'APPROVED' and expires_at > :now""",
                new MapSqlParameterSource("by", by).addValue("now", ts(now)).addValue("id", id)
                        .addValue("ver", version)) == 1;
    }

    public boolean activeElevation(UUID userId, String actionCode, Instant now) {
        Integer n = jdbc.queryForObject("""
                select count(*) from privileged_elevation
                where requested_by = :u and action_code = :a and status = 'APPROVED' and starts_at <= :now and expires_at > :now""",
                new MapSqlParameterSource("u", userId).addValue("a", actionCode).addValue("now", ts(now)), Integer.class);
        return n != null && n > 0;
    }

    // ---------------------------------------------------------------- two-person approvals
    private static final String APPROVAL_SELECT = """
            select p.id, p.requested_by, ru.full_name as requested_by_name, p.action_code, a.label as action_label,
                   p.subject_id, p.subject_label, p.reason, p.status, p.requested_at, p.decided_by,
                   du.full_name as decided_by_name, p.decided_at, p.decision_note, p.valid_until, p.used_at, p.version
            from privileged_approval p
            join privileged_action a on a.code = p.action_code
            join platform_user ru on ru.id = p.requested_by
            left join platform_user du on du.id = p.decided_by""";

    private static Approval approval(ResultSet rs, int i) throws SQLException {
        return new Approval(uuid(rs, "id"), uuid(rs, "requested_by"), rs.getString("requested_by_name"),
                rs.getString("action_code"), rs.getString("action_label"), uuid(rs, "subject_id"),
                rs.getString("subject_label"), rs.getString("reason"), rs.getString("status"), at(rs, "requested_at"),
                uuid(rs, "decided_by"), rs.getString("decided_by_name"), at(rs, "decided_at"), rs.getString("decision_note"),
                at(rs, "valid_until"), at(rs, "used_at"), rs.getLong("version"));
    }

    public List<Approval> approvals(String status, int limit) {
        return jdbc.query(APPROVAL_SELECT + """
                \s
                 where (:s = '' or p.status = :s)
                 order by (p.status = 'PENDING') desc, p.requested_at desc, p.id desc limit :limit""",
                new MapSqlParameterSource("s", status == null ? "" : status).addValue("limit", limit),
                PrivilegedStore::approval);
    }

    public Optional<Approval> approval(UUID id) {
        return jdbc.query(APPROVAL_SELECT + " where p.id = :id", new MapSqlParameterSource("id", id),
                PrivilegedStore::approval).stream().findFirst();
    }

    public int pendingApprovalOf(UUID userId, String actionCode, UUID subjectId) {
        Integer n = jdbc.queryForObject("""
                select count(*) from privileged_approval
                where requested_by = :u and action_code = :a and subject_id = :s and status = 'PENDING'""",
                new MapSqlParameterSource("u", userId).addValue("a", actionCode).addValue("s", subjectId), Integer.class);
        return n == null ? 0 : n;
    }

    public void insertApproval(UUID id, UUID by, String actionCode, UUID subjectId, String subjectLabel, String reason, Instant now) {
        jdbc.update("""
                insert into privileged_approval (id, requested_by, action_code, subject_id, subject_label, reason, requested_at)
                values (:id, :by, :a, :s, :l, :r, :now)""",
                new MapSqlParameterSource("id", id).addValue("by", by).addValue("a", actionCode).addValue("s", subjectId)
                        .addValue("l", subjectLabel).addValue("r", reason).addValue("now", ts(now)));
    }

    public boolean approve(UUID id, long version, UUID by, String note, Instant validUntil, Instant now) {
        return jdbc.update("""
                update privileged_approval set status = 'APPROVED', decided_by = :by, decided_at = :now, decision_note = :n,
                       valid_until = :v, version = version + 1
                where id = :id and version = :ver and status = 'PENDING'""",
                new MapSqlParameterSource("by", by).addValue("now", ts(now)).addValue("n", note)
                        .addValue("v", ts(validUntil)).addValue("id", id).addValue("ver", version)) == 1;
    }

    public boolean denyApproval(UUID id, long version, UUID by, String note, Instant now) {
        return jdbc.update("""
                update privileged_approval set status = 'DENIED', decided_by = :by, decided_at = :now, decision_note = :n,
                       version = version + 1
                where id = :id and version = :ver and status = 'PENDING'""",
                new MapSqlParameterSource("by", by).addValue("now", ts(now)).addValue("n", note).addValue("id", id)
                        .addValue("ver", version)) == 1;
    }

    public boolean cancelApproval(UUID id, long version, Instant now) {
        return jdbc.update("""
                update privileged_approval set status = 'CANCELLED', decided_at = :now, version = version + 1
                where id = :id and version = :ver and status in ('PENDING', 'APPROVED')""",
                new MapSqlParameterSource("now", ts(now)).addValue("id", id).addValue("ver", version)) == 1;
    }

    /** Uses the oldest still-valid approval for this person, action and subject; true when one was consumed. */
    public boolean consumeApproval(UUID userId, String actionCode, UUID subjectId, Instant now) {
        return jdbc.update("""
                update privileged_approval set status = 'USED', used_at = :now, version = version + 1
                where id = (select id from privileged_approval
                            where requested_by = :u and action_code = :a and subject_id = :s and status = 'APPROVED'
                              and valid_until > :now order by decided_at limit 1 for update skip locked)""",
                new MapSqlParameterSource("u", userId).addValue("a", actionCode).addValue("s", subjectId)
                        .addValue("now", ts(now))) == 1;
    }

    // ---------------------------------------------------------------- break-glass
    private static final String BG_SELECT = """
            select b.id, b.user_id, u.full_name, b.at, b.ip, b.reason, b.expires_at, b.reviewed_by, r.full_name as reviewer,
                   b.reviewed_at, b.review_note, b.version
            from break_glass_event b join platform_user u on u.id = b.user_id
            left join platform_user r on r.id = b.reviewed_by""";

    private static BreakGlassEvent bg(ResultSet rs, int i) throws SQLException {
        return new BreakGlassEvent(uuid(rs, "id"), uuid(rs, "user_id"), rs.getString("full_name"), at(rs, "at"),
                rs.getString("ip"), rs.getString("reason"), at(rs, "expires_at"), uuid(rs, "reviewed_by"),
                rs.getString("reviewer"), at(rs, "reviewed_at"), rs.getString("review_note"), rs.getLong("version"));
    }

    public List<BreakGlassEvent> breakGlassEvents(int limit) {
        return jdbc.query(BG_SELECT + " order by (b.reviewed_at is null) desc, b.at desc, b.id desc limit :limit",
                new MapSqlParameterSource("limit", limit), PrivilegedStore::bg);
    }

    public Optional<BreakGlassEvent> breakGlassEvent(UUID id) {
        return jdbc.query(BG_SELECT + " where b.id = :id", new MapSqlParameterSource("id", id), PrivilegedStore::bg)
                .stream().findFirst();
    }

    public void insertBreakGlass(UUID id, UUID userId, Instant at, String ip, String reason, Instant expiresAt) {
        jdbc.update("""
                insert into break_glass_event (id, user_id, at, ip, reason, expires_at) values (:id, :u, :at, :ip, :r, :e)""",
                new MapSqlParameterSource("id", id).addValue("u", userId).addValue("at", ts(at)).addValue("ip", ip)
                        .addValue("r", reason).addValue("e", ts(expiresAt)));
    }

    public boolean reviewBreakGlass(UUID id, long version, UUID by, String note, Instant now) {
        return jdbc.update("""
                update break_glass_event set reviewed_by = :by, reviewed_at = :now, review_note = :n, version = version + 1
                where id = :id and version = :ver and reviewed_by is null""",
                new MapSqlParameterSource("by", by).addValue("now", ts(now)).addValue("n", note).addValue("id", id)
                        .addValue("ver", version)) == 1;
    }

    /** True while a break-glass session of this account is still running. */
    public boolean breakGlassOpen(UUID userId, Instant now) {
        Integer n = jdbc.queryForObject("select count(*) from break_glass_event where user_id = :u and expires_at > :now",
                new MapSqlParameterSource("u", userId).addValue("now", ts(now)), Integer.class);
        return n != null && n > 0;
    }

    // ---------------------------------------------------------------- numbers for the overview
    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedCounts")
    public record Counts(long pendingElevations, long activeElevations, long pendingApprovals, long unreviewedBreakGlass,
            long staff, long staffWithKey, long breakGlassAccounts) {
    }

    public Counts counts(Instant now) {
        return jdbc.queryForObject("""
                select (select count(*) from privileged_elevation where status = 'PENDING'),
                       (select count(*) from privileged_elevation where status = 'APPROVED' and starts_at <= :now and expires_at > :now),
                       (select count(*) from privileged_approval where status = 'PENDING'),
                       (select count(*) from break_glass_event where reviewed_by is null),
                       (select count(*) from platform_user where active and not break_glass),
                       (select count(*) from platform_user u where active and not break_glass and exists
                            (select 1 from platform_security_key k where k.user_id = u.id and k.revoked_at is null)),
                       (select count(*) from platform_user where break_glass)""",
                new MapSqlParameterSource("now", ts(now)),
                (rs, i) -> new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                        rs.getLong(6), rs.getLong(7)));
    }

    public record Unreviewed(UUID id, UUID userId, String staffName, Instant at, String reason) {
    }

    /** Break-glass uses nobody has reviewed that happened before {@code before} and were not reminded since {@code remindedBefore}. */
    public List<Unreviewed> unreviewedDue(Instant before, Instant remindedBefore) {
        return jdbc.query("""
                select e.id, e.user_id, u.full_name, e.at, e.reason from break_glass_event e join platform_user u on u.id = e.user_id
                where e.reviewed_at is null and e.at <= :before and (e.reminded_at is null or e.reminded_at <= :rb) order by e.at""",
                new MapSqlParameterSource("before", java.sql.Timestamp.from(before)).addValue("rb", java.sql.Timestamp.from(remindedBefore)),
                (rs, n) -> new Unreviewed(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getString(5)));
    }

    public void markReminded(UUID eventId, Instant now) {
        jdbc.update("update break_glass_event set reminded_at = :now where id = :id", new MapSqlParameterSource("now", java.sql.Timestamp.from(now)).addValue("id", eventId));
    }
}
