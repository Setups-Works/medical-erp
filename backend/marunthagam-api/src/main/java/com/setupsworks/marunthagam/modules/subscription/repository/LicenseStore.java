package com.setupsworks.marunthagam.modules.subscription.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code license} rows (LIC-03). The table is platform data: finding a key and binding it run in the system scope
 * ({@code TenantContext.callAsSystem}, see {@code LicenseActivationService}); a business reads only the row bound to it
 * (row level security). Keys are only ever looked up by their keyed hash.
 */
@Repository
public class LicenseStore {

    /** What the licence carries, copied from the plan when it was issued. */
    public record Licence(UUID id, UUID planId, String edition, Integer maxUsers, Integer maxBranches,
            Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features, int graceDays, boolean trial,
            LocalDate startsAt, LocalDate expiresAt, String keyLast4) {
    }

    /** Why a key could not be bound, for the attempt log only (the person always sees the same answer). */
    public record Peek(String status, UUID tenantId, LocalDate expiresAt) {
    }

    /** The business's own live licence, for the page. */
    public record Live(UUID id, String status, String keyLast4, Instant activatedAt) {
    }

    /**
     * Everything the issuing page (LIC-02) must give for a new licence. {@code keyHash} is
     * {@code LicenseKeyHasher.hash(canonical key)}; {@code keyLast4} is {@code LicenseKeyCodec.last4(canonical key)}.
     */
    public record NewLicense(UUID id, byte[] keyHash, String keyLast4, UUID planId, String buyerName, String edition,
            Integer maxUsers, Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth,
            List<String> features, int graceDays, boolean trial, LocalDate startsAt, LocalDate expiresAt) {
    }

    private static final String LICENCE_COLUMNS = "id, plan_id, edition, max_users, max_branches, max_devices, "
            + "max_invoices_per_month, array_to_string(features, ',') as features, grace_days, is_trial, starts_at, "
            + "expires_at, key_last4";

    private final NamedParameterJdbcTemplate jdbc;

    LicenseStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Serialises activations of one business (rate limit count, ALREADY_ACTIVE check and bind). Released at commit. */
    public void lockTenant(UUID tenantId) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(:k, 0))::text",
                new MapSqlParameterSource("k", "license-activation:" + tenantId), String.class);
    }

    /** An unused key that has not run out, without taking it. */
    public Optional<Licence> usable(byte[] keyHash, LocalDate today) {
        return jdbc.query("select " + LICENCE_COLUMNS + """
                 from license where key_hash = :h and status = 'ISSUED' and tenant_id is null and expires_at >= :today""",
                new MapSqlParameterSource("h", keyHash).addValue("today", Date.valueOf(today)),
                (rs, i) -> licence(rs)).stream().findFirst();
    }

    /** Takes the key for the business as {@code status} (ACTIVE now, or SCHEDULED for its start date). */
    public Optional<Licence> take(byte[] keyHash, UUID tenantId, UUID userId, Instant now, String status,
            LocalDate startsAt, LocalDate expiresAt, BigDecimal proRataCredit) {
        return jdbc.query("""
                update license set status = :status, tenant_id = :t, activated_at = :now, activated_by = :u,
                       starts_at = :starts, expires_at = :expires, prorata_credit = :credit,
                       updated_at = :now, updated_by = :u, version = version + 1
                 where key_hash = :h and status = 'ISSUED' and tenant_id is null
                returning """ + " " + LICENCE_COLUMNS,
                new MapSqlParameterSource("t", tenantId).addValue("u", userId, Types.OTHER).addValue("status", status)
                        .addValue("now", Timestamp.from(now)).addValue("h", keyHash)
                        .addValue("starts", Date.valueOf(startsAt)).addValue("expires", Date.valueOf(expiresAt))
                        .addValue("credit", proRataCredit, Types.NUMERIC),
                (rs, i) -> licence(rs)).stream().findFirst();
    }

    public boolean hasScheduledLicense(UUID tenantId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from license where tenant_id = :t and status = 'SCHEDULED')",
                new MapSqlParameterSource("t", tenantId), Boolean.class));
    }

    /** The waiting renewal whose start date has come. */
    public Optional<Licence> dueScheduled(UUID tenantId, LocalDate today) {
        return jdbc.query("select " + LICENCE_COLUMNS
                + " from license where tenant_id = :t and status = 'SCHEDULED' and starts_at <= :today",
                new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)),
                (rs, i) -> licence(rs)).stream().findFirst();
    }

    public List<UUID> tenantsWithDueRenewal(LocalDate today) {
        return jdbc.queryForList("select tenant_id from license where status = 'SCHEDULED' and starts_at <= :today",
                new MapSqlParameterSource("today", Date.valueOf(today)), UUID.class);
    }

    public void promote(UUID licenseId, Instant now) {
        jdbc.update("""
                update license set status = 'ACTIVE', updated_at = :now, version = version + 1
                 where id = :id and status = 'SCHEDULED'""",
                new MapSqlParameterSource("id", licenseId).addValue("now", Timestamp.from(now)));
    }

    public void retire(UUID licenseId, UUID userId, Instant now) {
        jdbc.update("""
                update license set status = 'REVOKED', updated_at = :now, updated_by = :u, version = version + 1
                 where id = :id""",
                new MapSqlParameterSource("id", licenseId).addValue("u", userId, Types.OTHER)
                        .addValue("now", java.sql.Timestamp.from(now)));
    }

    public boolean hasLiveLicense(UUID tenantId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from license where tenant_id = :t and status in ('ACTIVE', 'SUSPENDED'))",
                new MapSqlParameterSource("t", tenantId), Boolean.class));
    }

    /**
     * Binds an unused, unexpired key to the business in ONE statement: of two simultaneous activations of the same key
     * exactly one updates the row, the other sees it taken and gets nothing back.
     */
    public Optional<Licence> bind(byte[] keyHash, UUID tenantId, UUID userId, Instant now, LocalDate today) {
        return jdbc.query("""
                update license set status = 'ACTIVE', tenant_id = :t, activated_at = :now, activated_by = :u,
                       updated_at = :now, updated_by = :u, version = version + 1
                 where key_hash = :h and status = 'ISSUED' and tenant_id is null and expires_at >= :today
                returning """ + " " + LICENCE_COLUMNS,
                new MapSqlParameterSource("t", tenantId).addValue("u", userId, Types.OTHER)
                        .addValue("now", Timestamp.from(now)).addValue("h", keyHash)
                        .addValue("today", Date.valueOf(today)),
                (rs, i) -> licence(rs)).stream().findFirst();
    }

    /** Looked up after {@link #bind} found nothing; the unknown-key path runs the same two statements. */
    public Optional<Peek> peek(byte[] keyHash) {
        return jdbc.query("select status, tenant_id, expires_at from license where key_hash = :h",
                new MapSqlParameterSource("h", keyHash),
                (rs, i) -> new Peek(rs.getString("status"), rs.getObject("tenant_id", UUID.class),
                        rs.getDate("expires_at").toLocalDate())).stream().findFirst();
    }

    public Optional<Live> findLive(UUID tenantId) {
        return jdbc.query("""
                select id, status, key_last4, activated_at from license
                 where tenant_id = :t and status in ('ACTIVE', 'SUSPENDED')""",
                new MapSqlParameterSource("t", tenantId),
                (rs, i) -> new Live(rs.getObject("id", UUID.class), rs.getString("status"), rs.getString("key_last4"),
                        rs.getTimestamp("activated_at").toInstant())).stream().findFirst();
    }

    /** For the issuing page (LIC-02) and tests: a new licence, status ISSUED, bound to nobody. */
    public void insert(NewLicense l, UUID by, Instant now) {
        jdbc.update("""
                insert into license (id, key_hash, key_last4, plan_id, buyer_name, edition, max_users, max_branches,
                    max_devices, max_invoices_per_month, features, grace_days, is_trial, starts_at, expires_at,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :hash, :last4, :plan, :buyer, :edition, :users, :branches, :devices, :invoices,
                    string_to_array(:features, ','), :grace, :trial, :starts, :expires, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", l.id()).addValue("hash", l.keyHash()).addValue("last4", l.keyLast4())
                        .addValue("plan", l.planId()).addValue("buyer", l.buyerName())
                        .addValue("edition", l.edition()).addValue("users", l.maxUsers(), Types.INTEGER)
                        .addValue("branches", l.maxBranches(), Types.INTEGER)
                        .addValue("devices", l.maxDevices(), Types.INTEGER)
                        .addValue("invoices", l.maxInvoicesPerMonth(), Types.INTEGER)
                        .addValue("features", String.join(",", l.features())).addValue("grace", l.graceDays())
                        .addValue("trial", l.trial()).addValue("starts", Date.valueOf(l.startsAt()))
                        .addValue("expires", Date.valueOf(l.expiresAt())).addValue("by", by, Types.OTHER)
                        .addValue("now", Timestamp.from(now)));
    }

    // ---- history (license_event, insert-only)

    public void event(UUID licenseId, String type, String summary, String reason, UUID byStaff, Instant now) {
        jdbc.update("""
                insert into license_event (id, license_id, type, summary, reason, by_staff, at)
                values (:id, :license, :type, :summary, :reason, :by, :at)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("license", licenseId).addValue("type", type)
                        .addValue("summary", summary.length() > 300 ? summary.substring(0, 300) : summary)
                        .addValue("reason", reason, Types.VARCHAR).addValue("by", byStaff, Types.OTHER)
                        .addValue("at", Timestamp.from(now)));
    }

    private static Licence licence(ResultSet rs) throws SQLException {
        String features = rs.getString("features");
        return new Licence(rs.getObject("id", UUID.class), rs.getObject("plan_id", UUID.class),
                rs.getString("edition"), rs.getObject("max_users", Integer.class),
                rs.getObject("max_branches", Integer.class), rs.getObject("max_devices", Integer.class),
                rs.getObject("max_invoices_per_month", Integer.class),
                features == null || features.isEmpty() ? List.of() : List.of(features.split(",")),
                rs.getInt("grace_days"), rs.getBoolean("is_trial"), rs.getDate("starts_at").toLocalDate(),
                rs.getDate("expires_at").toLocalDate(), rs.getString("key_last4"));
    }
}
