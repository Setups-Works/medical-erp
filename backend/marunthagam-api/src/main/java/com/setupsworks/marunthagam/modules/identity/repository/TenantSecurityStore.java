package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Passkeys, challenges, seen devices and networks, risky events, the policy and the live sessions over plain JDBC (SEC-12, SEC-13). Explicit tenant ids, so sign-in (no tenant yet) can use it as the system. */
@Repository
public class TenantSecurityStore {

    public record Passkey(UUID id, UUID userId, byte[] credentialId, byte[] publicKey, long signCount, String label, Instant createdAt, Instant lastUsedAt) {
    }

    public record Challenge(UUID id, UUID tenantId, UUID userId, String kind, byte[] challenge, Instant expiresAt, Instant usedAt, String deviceFp, String deviceLabel, String network) {
    }

    public record Policy(boolean alertNewDevice, boolean alertNewNetwork, boolean stepUpRisky, long version) {
    }

    public record Event(UUID id, UUID userId, String userName, String kind, String network, String device, String detail, Instant at) {
    }

    public record EventPage(List<Event> rows, long total) {
    }

    public record Person(UUID id, String name, String email, Instant lastLoginAt, int passkeys) {
    }

    public record Session(UUID familyId, UUID userId, String userName, String userAgent, String ip, Instant startedAt, Instant lastUsedAt) {
    }

    public record Device(UUID userId, String userName, String label, Instant firstSeen, Instant lastSeen) {
    }

    public record Check(String code, String label, int weight, String recommendation) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    TenantSecurityStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    // ---------------------------------------------------------------- passkeys and challenges

    public List<Passkey> passkeys(UUID tenantId, UUID userId) {
        return jdbc.query("select id, user_id, credential_id, public_key, sign_count, label, created_at, last_used_at from user_passkey where tenant_id = :t and user_id = :u order by created_at", new MapSqlParameterSource("t", tenantId).addValue("u", userId),
                (rs, n) -> new Passkey(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getBytes("credential_id"), rs.getBytes("public_key"), rs.getLong("sign_count"), rs.getString("label"), rs.getTimestamp("created_at").toInstant(), instant(rs.getTimestamp("last_used_at"))));
    }

    public boolean credentialExists(byte[] credentialId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from user_passkey where credential_id = :c)", new MapSqlParameterSource("c", credentialId), Boolean.class));
    }

    public void insertPasskey(UUID tenantId, UUID id, UUID userId, byte[] credentialId, byte[] publicKey, long signCount, String label, Instant now) {
        jdbc.update("insert into user_passkey (id, tenant_id, user_id, credential_id, public_key, sign_count, label, created_at) values (:id, :t, :u, :c, :k, :n, :l, :now)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("u", userId).addValue("c", credentialId).addValue("k", publicKey).addValue("n", signCount).addValue("l", label).addValue("now", Timestamp.from(now)));
    }

    public void touchPasskey(UUID id, long signCount, Instant now) {
        jdbc.update("update user_passkey set sign_count = :n, last_used_at = :now where id = :id", new MapSqlParameterSource("n", signCount).addValue("now", Timestamp.from(now)).addValue("id", id));
    }

    public Optional<String> deletePasskey(UUID tenantId, UUID userId, UUID id) {
        return jdbc.queryForList("delete from user_passkey where tenant_id = :t and user_id = :u and id = :id returning label", new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("id", id), String.class).stream().findFirst();
    }

    public void insertChallenge(UUID tenantId, UUID id, UUID userId, String kind, byte[] challenge, Instant expires) {
        insertChallenge(tenantId, id, userId, kind, challenge, expires, null, null, null);
    }

    public void insertChallenge(UUID tenantId, UUID id, UUID userId, String kind, byte[] challenge, Instant expires, String deviceFp, String deviceLabel, String network) {
        jdbc.update("insert into user_challenge (id, tenant_id, user_id, kind, challenge, expires_at, device_fp, device_label, network) values (:id, :t, :u, :k, :c, :e, :fp, :dl, :n)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("u", userId).addValue("k", kind).addValue("c", challenge).addValue("e", Timestamp.from(expires)).addValue("fp", deviceFp).addValue("dl", deviceLabel).addValue("n", network));
    }

    public Optional<Challenge> challenge(UUID id) {
        return jdbc.query("select id, tenant_id, user_id, kind, challenge, expires_at, used_at, device_fp, device_label, network from user_challenge where id = :id", new MapSqlParameterSource("id", id),
                (rs, n) -> new Challenge(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("kind"), rs.getBytes("challenge"), rs.getTimestamp("expires_at").toInstant(), instant(rs.getTimestamp("used_at")), rs.getString("device_fp"), rs.getString("device_label"), rs.getString("network"))).stream().findFirst();
    }

    /** True for the first caller only. */
    public boolean useChallenge(UUID id, Instant now) {
        return jdbc.update("update user_challenge set used_at = :now where id = :id and used_at is null", new MapSqlParameterSource("now", Timestamp.from(now)).addValue("id", id)) == 1;
    }

    // ---------------------------------------------------------------- seen devices and networks, events

    /** Has the person signed in from this device / network before? */
    public boolean seen(UUID userId, String kind, String value) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from login_seen where user_id = :u and kind = :k and value = :v)", new MapSqlParameterSource("u", userId).addValue("k", kind).addValue("v", value), Boolean.class));
    }

    /** Remembers the device / network (only after the sign-in is proven). */
    public void markSeen(UUID tenantId, UUID userId, String kind, String value, String label, Instant now) {
        jdbc.update("insert into login_seen (tenant_id, user_id, kind, value, label, first_seen, last_seen) values (:t, :u, :k, :v, :l, :now, :now) on conflict (user_id, kind, value) do update set last_seen = :now",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("k", kind).addValue("v", value).addValue("l", label).addValue("now", Timestamp.from(now)));
    }

    public boolean hasSeenAnything(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from login_seen where user_id = :u)", new MapSqlParameterSource("u", userId), Boolean.class));
    }

    public void insertEvent(UUID tenantId, UUID userId, String kind, String network, String device, String detail, Instant now) {
        jdbc.update("insert into login_event (id, tenant_id, user_id, kind, network, device, detail, at) values (:id, :t, :u, :k, :n, :d, :detail, :now)",
                new MapSqlParameterSource("id", UUID.randomUUID()).addValue("t", tenantId).addValue("u", userId).addValue("k", kind).addValue("n", network).addValue("d", device).addValue("detail", detail).addValue("now", Timestamp.from(now)));
    }

    public EventPage events(UUID tenantId, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("limit", limit).addValue("offset", offset);
        List<Event> rows = jdbc.query("select e.id, e.user_id, u.full_name, e.kind, e.network, e.device, e.detail, e.at from login_event e join app_user u on u.id = e.user_id where e.tenant_id = :t order by e.at desc, e.id limit :limit offset :offset", p,
                (rs, n) -> new Event(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("full_name"), rs.getString("kind"), rs.getString("network"), rs.getString("device"), rs.getString("detail"), rs.getTimestamp("at").toInstant()));
        long total = jdbc.queryForObject("select count(*) from login_event where tenant_id = :t", p, Long.class);
        return new EventPage(rows, total);
    }

    public long countEvents(UUID tenantId, String kind, Instant since) {
        return jdbc.queryForObject("select count(*) from login_event where tenant_id = :t and kind = :k and at >= :s", new MapSqlParameterSource("t", tenantId).addValue("k", kind).addValue("s", Timestamp.from(since)), Long.class);
    }

    // ---------------------------------------------------------------- policy

    public Optional<Policy> policy(UUID tenantId) {
        return jdbc.query("select alert_new_device, alert_new_network, step_up_risky, version from security_policy where tenant_id = :t", new MapSqlParameterSource("t", tenantId),
                (rs, n) -> new Policy(rs.getBoolean("alert_new_device"), rs.getBoolean("alert_new_network"), rs.getBoolean("step_up_risky"), rs.getLong("version"))).stream().findFirst();
    }

    public void insertPolicy(UUID tenantId, boolean device, boolean network, boolean stepUp, UUID by, Instant now) {
        jdbc.update("insert into security_policy (tenant_id, alert_new_device, alert_new_network, step_up_risky, updated_at, updated_by) values (:t, :d, :n, :s, :now, :by)",
                new MapSqlParameterSource("t", tenantId).addValue("d", device).addValue("n", network).addValue("s", stepUp).addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public boolean updatePolicy(UUID tenantId, long version, boolean device, boolean network, boolean stepUp, UUID by, Instant now) {
        return jdbc.update("update security_policy set alert_new_device = :d, alert_new_network = :n, step_up_risky = :s, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and version = :v",
                new MapSqlParameterSource("d", device).addValue("n", network).addValue("s", stepUp).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("v", version)) == 1;
    }

    // ---------------------------------------------------------------- the centre

    public List<Check> checks() {
        return jdbc.query("select code, label, weight, recommendation from security_check order by sort_order", (rs, n) -> new Check(rs.getString("code"), rs.getString("label"), rs.getInt("weight"), rs.getString("recommendation")));
    }

    public List<Person> people(UUID tenantId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("select u.id, u.full_name, u.email, u.last_login_at, (select count(*) from user_passkey p where p.user_id = u.id) as keys from app_user u where u.tenant_id = :t and u.id in (:ids) and u.status = 'ACTIVE' order by u.full_name",
                new MapSqlParameterSource("t", tenantId).addValue("ids", ids), (rs, n) -> new Person(rs.getObject("id", UUID.class), rs.getString("full_name"), rs.getString("email"), instant(rs.getTimestamp("last_login_at")), rs.getInt("keys")));
    }

    public long activeUsers(UUID tenantId) {
        return jdbc.queryForObject("select count(*) from app_user where tenant_id = :t and status = 'ACTIVE'", new MapSqlParameterSource("t", tenantId), Long.class);
    }

    public long usersWithPasskey(UUID tenantId) {
        return jdbc.queryForObject("select count(distinct p.user_id) from user_passkey p join app_user u on u.id = p.user_id where p.tenant_id = :t and u.status = 'ACTIVE'", new MapSqlParameterSource("t", tenantId), Long.class);
    }

    public long staleUsers(UUID tenantId, Instant before) {
        return jdbc.queryForObject("select count(*) from app_user where tenant_id = :t and status = 'ACTIVE' and created_at < :b and (last_login_at is null or last_login_at < :b)", new MapSqlParameterSource("t", tenantId).addValue("b", Timestamp.from(before)), Long.class);
    }

    public List<Session> sessions(UUID tenantId, Instant now) {
        return jdbc.query("""
                select t.family_id, t.user_id, u.full_name, t.user_agent, t.created_by_ip, (select min(x.created_at) from refresh_token x where x.family_id = t.family_id) as started, t.created_at as last_used
                  from refresh_token t join app_user u on u.id = t.user_id
                 where t.tenant_id = :t and t.revoked_at is null and t.expires_at > :now order by t.created_at desc""",
                new MapSqlParameterSource("t", tenantId).addValue("now", Timestamp.from(now)),
                (rs, n) -> new Session(rs.getObject("family_id", UUID.class), rs.getObject("user_id", UUID.class), rs.getString("full_name"), rs.getString("user_agent"), rs.getString("created_by_ip"), rs.getTimestamp("started").toInstant(), rs.getTimestamp("last_used").toInstant()));
    }

    /** The user the session belongs to, when it is this business's and still live. */
    public Optional<UUID> endSession(UUID tenantId, UUID familyId, Instant now) {
        return jdbc.queryForList("update refresh_token set revoked_at = :now where tenant_id = :t and family_id = :f and revoked_at is null returning user_id", new MapSqlParameterSource("now", Timestamp.from(now)).addValue("t", tenantId).addValue("f", familyId), UUID.class).stream().findFirst();
    }

    public List<Device> devices(UUID tenantId, Instant since, int limit) {
        return jdbc.query("select s.user_id, u.full_name, s.label, s.first_seen, s.last_seen from login_seen s join app_user u on u.id = s.user_id where s.tenant_id = :t and s.kind = 'DEVICE' and s.last_seen >= :since order by s.last_seen desc limit :limit",
                new MapSqlParameterSource("t", tenantId).addValue("since", Timestamp.from(since)).addValue("limit", limit),
                (rs, n) -> new Device(rs.getObject("user_id", UUID.class), rs.getString("full_name"), rs.getString("label"), rs.getTimestamp("first_seen").toInstant(), rs.getTimestamp("last_seen").toInstant()));
    }
}
