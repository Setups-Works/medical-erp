package com.setupsworks.marunthagam.modules.trade.repository;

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

/** {@code portal_access} and {@code portal_session} (WHS-10): a customer's way into the retailer portal. */
@Repository
public class PortalAccessStore {

    private static final String SELECT = """
            select id, tenant_id, customer_id, branch_id, shop_code, show_stock_qty, status, password_hash, link_expires_at,
                   failed_attempts, locked_until, last_sign_in_at, ended_at, version from portal_access where\s""";

    private final NamedParameterJdbcTemplate jdbc;

    PortalAccessStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Row(UUID id, UUID tenantId, UUID customerId, UUID branchId, String shopCode, boolean showStockQty,
            String status, String passwordHash, Instant linkExpiresAt, int failedAttempts, Instant lockedUntil,
            Instant lastSignInAt, Instant endedAt, long version) {

        public boolean active() {
            return "ACTIVE".equals(status);
        }

        public boolean ended() {
            return "ENDED".equals(status);
        }
    }

    public void insert(UUID id, UUID tenantId, UUID customerId, UUID branchId, String shopCode, boolean showStockQty,
            String linkHash, Instant linkExpiresAt, UUID userId, Instant now) {
        jdbc.update("""
                insert into portal_access (id, tenant_id, customer_id, branch_id, shop_code, show_stock_qty, link_hash,
                                           link_expires_at, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :customer, :branch, :code, :show, :hash, :expires, :now, :by, :now, :by)""",
                of(tenantId, id, now).addValue("customer", customerId).addValue("branch", branchId).addValue("code", shopCode)
                        .addValue("show", showStockQty).addValue("hash", linkHash)
                        .addValue("expires", Timestamp.from(linkExpiresAt)).addValue("by", userId));
    }

    public List<Row> all(UUID tenantId) {
        return jdbc.query(SELECT + "tenant_id = :t order by (status = 'ENDED'), created_at desc, id",
                new MapSqlParameterSource("t", tenantId), PortalAccessStore::row);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return one(SELECT + "tenant_id = :t and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id));
    }

    public Optional<Row> openFor(UUID tenantId, UUID customerId) {
        return one(SELECT + "tenant_id = :t and customer_id = :c and status <> 'ENDED'",
                new MapSqlParameterSource("t", tenantId).addValue("c", customerId));
    }

    /** Only with RLS bypassed: the link, the shop code with its password or the session is what proves who asks. */
    public Optional<Row> byLink(String linkHash, Instant now, boolean forUpdate) {
        return one(SELECT + "link_hash = :hash and link_expires_at > :now" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("hash", linkHash).addValue("now", Timestamp.from(now)));
    }

    /** As {@link #byLink}. */
    public Optional<Row> lockByShopCode(String shopCode) {
        return one(SELECT + "shop_code = :code for update", new MapSqlParameterSource("code", shopCode));
    }

    /** As {@link #byLink}. */
    public Optional<Row> bySession(String tokenHash, Instant now) {
        return one(SELECT + "status = 'ACTIVE' and id = (select access_id from portal_session where token_hash = :hash and expires_at > :now)",
                new MapSqlParameterSource("hash", tokenHash).addValue("now", Timestamp.from(now)));
    }

    /** A new link: the old password and every sign-in stop working when it is used, not before. */
    public void newLink(UUID tenantId, UUID id, String linkHash, Instant expiresAt, UUID userId, Instant now) {
        jdbc.update("update portal_access set link_hash = :hash, link_expires_at = :expires," + TOUCH,
                of(tenantId, id, now).addValue("hash", linkHash).addValue("expires", Timestamp.from(expiresAt)).addValue("by", userId));
    }

    public void activate(UUID tenantId, UUID id, String passwordHash, Instant now) {
        jdbc.update("""
                update portal_access set status = 'ACTIVE', password_hash = :hash, link_hash = null, link_expires_at = null,
                       failed_attempts = 0, locked_until = null, activated_at = coalesce(activated_at, :now),""" + TOUCH,
                of(tenantId, id, now).addValue("hash", passwordHash).addValue("by", null));
    }

    public void signedIn(UUID tenantId, UUID id, Instant now) {
        jdbc.update("update portal_access set failed_attempts = 0, locked_until = null, last_sign_in_at = :now where tenant_id = :t and id = :id",
                of(tenantId, id, now));
    }

    public void failed(UUID tenantId, UUID id, int attempts, Instant lockedUntil) {
        jdbc.update("update portal_access set failed_attempts = :n, locked_until = :until where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("n", attempts)
                        .addValue("until", lockedUntil == null ? null : Timestamp.from(lockedUntil)));
    }

    public void showStock(UUID tenantId, UUID id, boolean show, UUID userId, Instant now) {
        jdbc.update("update portal_access set show_stock_qty = :show," + TOUCH,
                of(tenantId, id, now).addValue("show", show).addValue("by", userId));
    }

    public void end(UUID tenantId, UUID id, UUID userId, Instant now) {
        endSessions(tenantId, id);
        jdbc.update("""
                update portal_access set status = 'ENDED', ended_at = :now, password_hash = null, link_hash = null,
                       link_expires_at = null,""" + TOUCH, of(tenantId, id, now).addValue("by", userId));
    }

    public int repointCustomer(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update portal_access set customer_id = :keep, version = version + 1 where tenant_id = :t and customer_id = :merged",
                new MapSqlParameterSource("t", tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    public long countCustomer(UUID tenantId, UUID customerId) {
        Long n = jdbc.queryForObject("select count(*) from portal_access where tenant_id = :t and customer_id = :c",
                new MapSqlParameterSource("t", tenantId).addValue("c", customerId), Long.class);
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------------ sessions

    public void openSession(UUID id, UUID tenantId, UUID accessId, String tokenHash, Instant expiresAt, Instant now) {
        jdbc.update("delete from portal_session where tenant_id = :t and access_id = :id and expires_at <= :now", of(tenantId, accessId, now));
        jdbc.update("""
                insert into portal_session (id, tenant_id, access_id, token_hash, created_at, expires_at)
                values (:session, :t, :id, :hash, :now, :expires)""", of(tenantId, accessId, now).addValue("session", id)
                        .addValue("hash", tokenHash).addValue("expires", Timestamp.from(expiresAt)));
    }

    /** As {@link #byLink}. */
    public void closeSession(String tokenHash) {
        jdbc.update("delete from portal_session where token_hash = :hash", new MapSqlParameterSource("hash", tokenHash));
    }

    public void endSessions(UUID tenantId, UUID accessId) {
        jdbc.update("delete from portal_session where tenant_id = :t and access_id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", accessId));
    }

    private static final String TOUCH = " updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id";

    private static MapSqlParameterSource of(UUID tenantId, UUID id, Instant now) {
        return new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("now", Timestamp.from(now));
    }

    private Optional<Row> one(String sql, MapSqlParameterSource p) {
        return jdbc.query(sql, p, PortalAccessStore::row).stream().findFirst();
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("customer_id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("shop_code"),
                rs.getBoolean("show_stock_qty"), rs.getString("status"), rs.getString("password_hash"),
                instant(rs, "link_expires_at"), rs.getInt("failed_attempts"), instant(rs, "locked_until"),
                instant(rs, "last_sign_in_at"), instant(rs, "ended_at"), rs.getLong("version"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
