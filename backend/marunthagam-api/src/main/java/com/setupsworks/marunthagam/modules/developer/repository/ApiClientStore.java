package com.setupsworks.marunthagam.modules.developer.repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** API keys of a business and Marunthagam's list of scopes (V202612302600). */
@Repository
public class ApiClientStore {

    private final JdbcTemplate jdbc;

    ApiClientStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Endpoint(String scope, String method, String path, String summary) {
    }

    public record Scope(String code, String label, String description, List<String> permissions, boolean writes,
            boolean personalData) {
    }

    /** {@code calls}, {@code refused}, {@code failed}: since the day asked for. */
    public record Key(UUID id, String name, String clientId, String secretHint, Instant previousValidUntil,
            List<String> scopes, int requestsPerMinute, List<String> allowedIps, LocalDate expiresOn, UUID ownerId,
            String ownerName, boolean ownerActive, Instant createdAt, Instant lastUsedAt, Instant revokedAt, long version,
            long calls, long refused, long failed) {
    }

    public record Secret(UUID id, UUID tenantId, String hash, String previousHash, Instant previousValidUntil) {
    }

    public record Values(String name, List<String> scopes, int requestsPerMinute, List<String> allowedIps,
            LocalDate expiresOn) {
    }

    public List<Scope> scopes() {
        return jdbc.query("select code, label, description, permissions, writes, personal_data from api_scope order by sort_order",
                (rs, n) -> new Scope(rs.getString(1), rs.getString(2), rs.getString(3), strings(rs.getArray(4)),
                        rs.getBoolean(5), rs.getBoolean(6)));
    }

    public List<Endpoint> endpoints() {
        return jdbc.query("""
                select e.scope_code, e.method, e.path, e.summary from api_scope_endpoint e join api_scope s on s.code = e.scope_code
                 order by s.sort_order, e.sort_order""",
                (rs, n) -> new Endpoint(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    private static final String KEYS = """
            select c.*, u.full_name, u.status = 'ACTIVE' as owner_active, coalesce(sum(g.calls), 0) as calls,
                   coalesce(sum(g.refused), 0) as refused, coalesce(sum(g.failed), 0) as failed
              from api_client c join app_user u on u.id = c.owner_id
              left join api_client_usage g on g.tenant_id = c.tenant_id and g.client_id = c.id and g.day >= ?
             where c.tenant_id = ? %s group by c.id, u.id order by c.revoked_at is not null, c.created_at desc""";

    public List<Key> list(UUID tenantId, LocalDate since) {
        return jdbc.query(KEYS.formatted(""), ApiClientStore::key, since, tenantId);
    }

    public Optional<Key> find(UUID tenantId, UUID id, LocalDate since) {
        return jdbc.query(KEYS.formatted("and c.id = ?"), ApiClientStore::key, since, tenantId, id).stream().findFirst();
    }

    public int working(UUID tenantId) {
        Integer n = jdbc.queryForObject("select count(*) from api_client where tenant_id = ? and revoked_at is null",
                Integer.class, tenantId);
        return n == null ? 0 : n;
    }

    public void insert(UUID tenantId, UUID id, Values v, String clientId, String hash, String hint, UUID by, Instant now) {
        Timestamp at = Timestamp.from(now);
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    insert into api_client (id, tenant_id, name, client_id, secret_hash, secret_hint, scopes,
                        requests_per_minute, allowed_ips, expires_on, owner_id, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""");
            ps.setObject(1, id);
            ps.setObject(2, tenantId);
            ps.setString(3, v.name());
            ps.setString(4, clientId);
            ps.setString(5, hash);
            ps.setString(6, hint);
            ps.setArray(7, con.createArrayOf("text", v.scopes().toArray()));
            ps.setInt(8, v.requestsPerMinute());
            ps.setArray(9, con.createArrayOf("text", v.allowedIps().toArray()));
            ps.setObject(10, v.expiresOn());
            ps.setObject(11, by);
            ps.setTimestamp(12, at);
            ps.setObject(13, by);
            ps.setTimestamp(14, at);
            ps.setObject(15, by);
            return ps;
        });
    }

    /** @return false when someone else changed the key meanwhile, or it is revoked */
    public boolean update(UUID tenantId, UUID id, long version, Values v, UUID by, Instant now) {
        return jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    update api_client set name = ?, scopes = ?, requests_per_minute = ?, allowed_ips = ?, expires_on = ?,
                           updated_at = ?, updated_by = ?, version = version + 1
                     where tenant_id = ? and id = ? and version = ? and revoked_at is null""");
            ps.setString(1, v.name());
            ps.setArray(2, con.createArrayOf("text", v.scopes().toArray()));
            ps.setInt(3, v.requestsPerMinute());
            ps.setArray(4, con.createArrayOf("text", v.allowedIps().toArray()));
            ps.setObject(5, v.expiresOn());
            ps.setTimestamp(6, Timestamp.from(now));
            ps.setObject(7, by);
            ps.setObject(8, tenantId);
            ps.setObject(9, id);
            ps.setLong(10, version);
            return ps;
        }) == 1;
    }

    /** The present secret keeps working until {@code overlapUntil}, so the other program can be changed calmly. */
    public boolean renew(UUID tenantId, UUID id, String hash, String hint, Instant overlapUntil, UUID by, Instant now) {
        return jdbc.update("""
                update api_client set previous_secret_hash = secret_hash, previous_valid_until = ?, secret_hash = ?, secret_hint = ?,
                       updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ? and revoked_at is null""", Timestamp.from(overlapUntil), hash, hint,
                Timestamp.from(now), by, tenantId, id) == 1;
    }

    public boolean revoke(UUID tenantId, UUID id, UUID by, Instant now) {
        Timestamp at = Timestamp.from(now);
        return jdbc.update("""
                update api_client set revoked_at = ?, revoked_by = ?, updated_at = ?, updated_by = ?, version = version + 1
                 where tenant_id = ? and id = ? and revoked_at is null""", at, by, at, by, tenantId, id) == 1;
    }

    /** For the token endpoint, where no business is known yet: only the key id finds the row. */
    public Optional<Secret> secret(String clientId) {
        return TenantContext.callAsSystem(() -> jdbc.query("""
                select id, tenant_id, secret_hash, previous_secret_hash, previous_valid_until from api_client
                 where client_id = ? and revoked_at is null""",
                (rs, n) -> new Secret(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), instant(rs, "previous_valid_until")), clientId).stream().findFirst());
    }

    private static Key key(ResultSet rs, int n) throws SQLException {
        return new Key(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("client_id"),
                rs.getString("secret_hint"), instant(rs, "previous_valid_until"), strings(rs.getArray("scopes")),
                rs.getInt("requests_per_minute"), strings(rs.getArray("allowed_ips")),
                rs.getObject("expires_on", LocalDate.class), rs.getObject("owner_id", UUID.class),
                rs.getString("full_name"), rs.getBoolean("owner_active"), instant(rs, "created_at"),
                instant(rs, "last_used_at"), instant(rs, "revoked_at"), rs.getLong("version"), rs.getLong("calls"),
                rs.getLong("refused"), rs.getLong("failed"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static List<String> strings(Array a) throws SQLException {
        return Arrays.asList((String[]) a.getArray());
    }
}
