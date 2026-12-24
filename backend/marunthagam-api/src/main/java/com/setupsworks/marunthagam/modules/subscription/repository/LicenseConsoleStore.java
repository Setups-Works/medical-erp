package com.setupsworks.marunthagam.modules.subscription.repository;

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

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Staff reads and changes of {@code license} (LIC-02, LIC-08); runs in the platform realm (row level security). */
@Repository
public class LicenseConsoleStore {

    public record Row(UUID id, String keyLast4, UUID planId, String planCode, String planName, String buyerName,
            String buyerGstin, String buyerEmail, String buyerPhone, String edition, Integer maxUsers,
            Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features,
            int graceDays, boolean trial, LocalDate startsAt, LocalDate expiresAt, String status, UUID tenantId,
            String tenantName, Instant activatedAt, String notes, Instant createdAt, long version) {
    }

    public record Buyer(String name, String gstin, String email, String phone, String notes) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "LicenseEvent")
    public record Event(String type, String summary, String reason, String staffName, Instant at) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "LicenseActivationTry")
    public record Attempt(Instant at, String outcome, String tenantName, String sourceIp) {
    }

    public record Filter(String status, UUID planId, LocalDate expiringBefore, String q) {
    }

    private static final String SELECT = "select l.id, l.key_last4, l.plan_id, p.code as plan_code, "
            + "p.name as plan_name, l.buyer_name, l.buyer_gstin, l.buyer_email, l.buyer_phone, l.edition, "
            + "l.max_users, l.max_branches, l.max_devices, l.max_invoices_per_month, "
            + "array_to_string(l.features, ',') as features, l.grace_days, l.is_trial, l.starts_at, l.expires_at, "
            + "l.status, l.tenant_id, t.name as tenant_name, l.activated_at, l.notes, l.created_at, l.version "
            + "from license l join plan p on p.id = l.plan_id left join tenant t on t.id = l.tenant_id";

    private static final String WHERE = """
             where (cast(:status as text) is null or l.status = :status)
               and (cast(:plan as uuid) is null or l.plan_id = :plan)
               and (cast(:before as date) is null or (l.expires_at < :before and l.status <> 'REVOKED'))
               and (cast(:q as text) is null or lower(l.buyer_name) like :q or lower(coalesce(l.buyer_email, '')) like :q
                    or l.buyer_phone like :q or lower(l.key_last4) like :q or lower(coalesce(t.name, '')) like :q)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    LicenseConsoleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> page(Filter f, long offset, int limit) {
        return jdbc.query(SELECT + WHERE + " order by l.created_at desc, l.id offset :offset limit :limit",
                params(f).addValue("offset", offset).addValue("limit", limit), LicenseConsoleStore::row);
    }

    public long count(Filter f) {
        Long n = jdbc.queryForObject("select count(*) from license l left join tenant t on t.id = l.tenant_id" + WHERE,
                params(f), Long.class);
        return n == null ? 0 : n;
    }

    public Optional<Row> find(UUID id) {
        return jdbc.query(SELECT + " where l.id = :id", new MapSqlParameterSource("id", id), LicenseConsoleStore::row)
                .stream().findFirst();
    }

    public Optional<UUID> byIdempotencyKey(UUID key) {
        return jdbc.queryForList("select id from license where idempotency_key = :k",
                new MapSqlParameterSource("k", key), UUID.class).stream().findFirst();
    }

    /** The buyer's contact details and notes of a licence just inserted, and the request's replay key. */
    public void describe(UUID id, Buyer b, UUID idempotencyKey) {
        jdbc.update("""
                update license set buyer_gstin = :gstin, buyer_email = :email, buyer_phone = :phone, notes = :notes,
                    idempotency_key = :key where id = :id""",
                new MapSqlParameterSource("id", id).addValue("gstin", b.gstin(), Types.CHAR)
                        .addValue("email", b.email(), Types.VARCHAR).addValue("phone", b.phone(), Types.VARCHAR)
                        .addValue("notes", b.notes(), Types.VARCHAR).addValue("key", idempotencyKey, Types.OTHER));
    }

    /** Writes the changeable parts back; false when the version moved on. */
    public boolean update(Row r, byte[] newKeyHash, UUID by, Instant now) {
        return jdbc.update("""
                update license set plan_id = :plan, edition = :edition, max_users = :users, max_branches = :branches,
                    max_devices = :devices, max_invoices_per_month = :invoices,
                    features = string_to_array(:features, ','), grace_days = :grace, expires_at = :expires,
                    status = :status, tenant_id = :tenant, activated_at = :activated, key_last4 = :last4,
                    key_hash = coalesce(cast(:hash as bytea), key_hash), updated_at = :now, updated_by = :by,
                    version = version + 1
                 where id = :id and version = :version""",
                new MapSqlParameterSource("id", r.id()).addValue("plan", r.planId()).addValue("edition", r.edition())
                        .addValue("users", r.maxUsers(), Types.INTEGER)
                        .addValue("branches", r.maxBranches(), Types.INTEGER)
                        .addValue("devices", r.maxDevices(), Types.INTEGER)
                        .addValue("invoices", r.maxInvoicesPerMonth(), Types.INTEGER)
                        .addValue("features", String.join(",", r.features())).addValue("grace", r.graceDays())
                        .addValue("expires", Date.valueOf(r.expiresAt())).addValue("status", r.status())
                        .addValue("tenant", r.tenantId(), Types.OTHER)
                        .addValue("activated", r.activatedAt() == null ? null : Timestamp.from(r.activatedAt()),
                                Types.TIMESTAMP)
                        .addValue("last4", r.keyLast4()).addValue("hash", newKeyHash, Types.BINARY)
                        .addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER)
                        .addValue("version", r.version())) == 1;
    }

    public boolean tenantHasLiveLicense(UUID tenantId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from license where tenant_id = :t and status in ('ACTIVE', 'SUSPENDED'))",
                new MapSqlParameterSource("t", tenantId), Boolean.class));
    }

    public List<Event> events(UUID licenseId) {
        return jdbc.query("""
                select e.type, e.summary, e.reason, u.full_name, e.at from license_event e
                  left join platform_user u on u.id = e.by_staff
                 where e.license_id = :id order by e.at desc, e.id desc""", new MapSqlParameterSource("id", licenseId),
                (rs, i) -> new Event(rs.getString("type"), rs.getString("summary"), rs.getString("reason"),
                        rs.getString("full_name"), rs.getTimestamp("at").toInstant()));
    }

    public List<Attempt> attempts(UUID licenseId) {
        return jdbc.query("""
                select a.at, a.outcome, t.name, a.source_ip from license_activation_attempt a
                  left join tenant t on t.id = a.tenant_id
                 where a.license_id = :id order by a.at desc limit 50""", new MapSqlParameterSource("id", licenseId),
                (rs, i) -> new Attempt(rs.getTimestamp("at").toInstant(), rs.getString("outcome"),
                        rs.getString("name"), rs.getString("source_ip")));
    }

    private static MapSqlParameterSource params(Filter f) {
        String q = f.q() == null || f.q().isBlank() ? null
                : "%" + f.q().trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%";
        return new MapSqlParameterSource().addValue("status", f.status(), Types.VARCHAR)
                .addValue("plan", f.planId(), Types.OTHER)
                .addValue("before", f.expiringBefore() == null ? null : Date.valueOf(f.expiringBefore()), Types.DATE)
                .addValue("q", q, Types.VARCHAR);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        String features = rs.getString("features");
        Timestamp activated = rs.getTimestamp("activated_at");
        return new Row(rs.getObject("id", UUID.class), rs.getString("key_last4"), rs.getObject("plan_id", UUID.class),
                rs.getString("plan_code"), rs.getString("plan_name"), rs.getString("buyer_name"),
                rs.getString("buyer_gstin"), rs.getString("buyer_email"), rs.getString("buyer_phone"),
                rs.getString("edition"), rs.getObject("max_users", Integer.class),
                rs.getObject("max_branches", Integer.class), rs.getObject("max_devices", Integer.class),
                rs.getObject("max_invoices_per_month", Integer.class),
                features == null || features.isEmpty() ? List.of() : List.of(features.split(",")),
                rs.getInt("grace_days"), rs.getBoolean("is_trial"), rs.getDate("starts_at").toLocalDate(),
                rs.getDate("expires_at").toLocalDate(), rs.getString("status"),
                rs.getObject("tenant_id", UUID.class), rs.getString("tenant_name"),
                activated == null ? null : activated.toInstant(), rs.getString("notes"),
                rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }
}
