package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Credit terms of customers (party.credit_limit, party.credit_days) and the credit overrides (credit_override), PTY-07.
 * Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. The database clock ({@code now()}) decides
 * whether an override has run out; nothing here reads the application clock for that.
 */
@Repository
public class CreditStore {

    public record Customer(UUID id, String type, String code, String name, BigDecimal creditLimit, Integer creditDays,
            long version, boolean active, boolean merged, BigDecimal openingBalance, String openingSide,
            String groupName, BigDecimal groupLimit, Integer groupDays, Integer maxOpenBills, Integer maxBillAgeDays) {

        /** The customer's own limit / days, else the group's (PTY-12); {@code creditLimit} / {@code creditDays} are the own values. */
        public CreditRules.Effective effective() {
            return CreditRules.effective(creditLimit, creditDays, groupLimit, groupDays);
        }
    }

    /** {@code status} is the stored one; {@code expired}: ACTIVE but past valid_until (so it can no longer be used). */
    public record OverrideRow(UUID id, UUID partyId, BigDecimal amount, Instant validUntil, String reason, String status,
            boolean expired, UUID grantedBy, Instant grantedAt, UUID revokedBy, Instant revokedAt, Instant usedAt,
            UUID usedDocumentId, BigDecimal usedAmount) {

        /** What a reader shows: an ACTIVE row past its time is EXPIRED. */
        public String effectiveStatus() {
            return expired ? "EXPIRED" : status;
        }
    }

    private static final String CUSTOMER = """
            select p.id, p.party_type, p.code, p.name, p.credit_limit, p.credit_days, p.version, p.is_active,
                   p.merged_into_id is not null as merged,
                   p.opening_balance, p.opening_side, g.name as group_name, g.credit_limit as group_limit,
                   g.credit_days as group_days, p.credit_max_open_bills, p.credit_max_bill_age_days
              from party p
              left join party_group g on g.id = p.party_group_id and g.tenant_id = p.tenant_id
             where p.tenant_id = :tenantId and p.party_type in ('CUSTOMER', 'RETAILER')""";

    private static final String OVERRIDE = """
            select o.id, o.party_id, o.amount, o.valid_until, o.reason, o.status,
                   (o.status = 'ACTIVE' and o.valid_until <= now()) as expired, o.granted_by, o.granted_at,
                   o.revoked_by, o.revoked_at, o.used_at, o.used_document_id, o.used_amount
              from credit_override o
             where o.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    CreditStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- customers

    public Optional<Customer> customer(UUID tenantId, UUID id) {
        return jdbc.query(CUSTOMER + " and p.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> customer(rs)).stream()
                .findFirst();
    }

    /** Active customers not merged into another, by name; {@code search} matches name, code or phone, case ignored. */
    public List<Customer> customers(UUID tenantId, String search) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        String like = "";
        if (search != null) {
            like = " and (lower(p.name) like :pattern escape '\\' or lower(p.code) like :pattern escape '\\'"
                    + " or p.phone like :pattern escape '\\')";
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        return jdbc.query(CUSTOMER + " and p.is_active and p.merged_into_id is null" + like
                + " order by lower(p.name), p.id", p, (rs, n) -> customer(rs));
    }

    /** False when the version moved on. */
    public boolean setTerms(UUID tenantId, UUID id, BigDecimal limit, Integer days, Integer maxOpenBills, Integer maxBillAgeDays,
            long version, UUID by, Instant now) {
        return jdbc.update("""
                update party set credit_limit = :limit, credit_days = :days,
                       credit_max_open_bills = :maxBills, credit_max_bill_age_days = :maxAge, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version
                   and party_type in ('CUSTOMER', 'RETAILER')""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("version", version)
                        .addValue("limit", limit, Types.NUMERIC).addValue("days", days, Types.INTEGER)
                        .addValue("maxBills", maxOpenBills, Types.INTEGER).addValue("maxAge", maxBillAgeDays, Types.INTEGER)
                        .addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    // ---------------------------------------------------------------- overrides

    /** Marks this customer's ACTIVE override that has run out as EXPIRED, so a new one can be granted. */
    public void expireStale(UUID tenantId, UUID partyId, UUID by, Instant now) {
        jdbc.update("""
                update credit_override set status = 'EXPIRED', remaining = 0, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and status = 'ACTIVE' and valid_until <= now()""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId)
                        .addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    /** The database's own time: the reference for "valid until". */
    public Instant databaseNow() {
        return jdbc.getJdbcOperations().queryForObject("select now()", Timestamp.class).toInstant();
    }

    /** False when the customer already has an ACTIVE override (the unique index). */
    public boolean insertOverride(UUID tenantId, UUID id, UUID partyId, BigDecimal amount, Instant validUntil,
            String reason, UUID by, Instant now) {
        return jdbc.update("""
                insert into credit_override (id, tenant_id, party_id, amount, remaining, valid_until, reason, status,
                    granted_by, granted_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :amount, :amount, :validUntil, :reason, 'ACTIVE', :by, :now, :now,
                    :by, :now, :by)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("partyId", partyId)
                        .addValue("amount", amount).addValue("validUntil", Timestamp.from(validUntil))
                        .addValue("reason", reason).addValue("by", by).addValue("now", Timestamp.from(now))) == 1;
    }

    public Optional<OverrideRow> override(UUID tenantId, UUID partyId, UUID id) {
        return jdbc.query(OVERRIDE + " and o.party_id = :partyId and o.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("id", id),
                (rs, n) -> override(rs)).stream().findFirst();
    }

    /** Newest first. */
    public List<OverrideRow> overrides(UUID tenantId, UUID partyId) {
        return jdbc.query(OVERRIDE + " and o.party_id = :partyId order by o.granted_at desc, o.id desc",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId), (rs, n) -> override(rs));
    }

    /** The overrides that can still be used right now, by customer. */
    public Map<UUID, OverrideRow> live(UUID tenantId, Collection<UUID> partyIds) {
        Map<UUID, OverrideRow> out = new LinkedHashMap<>();
        if (partyIds.isEmpty()) {
            return out;
        }
        jdbc.query(OVERRIDE + " and o.party_id in (:ids) and o.status = 'ACTIVE' and o.valid_until > now()",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", partyIds),
                rs -> {
                    OverrideRow o = override(rs);
                    out.put(o.partyId(), o);
                });
        return out;
    }

    /** False when the override is not ACTIVE any more (used, revoked, expired, or time ran out). */
    public boolean revoke(UUID tenantId, UUID partyId, UUID id, UUID by, Instant now) {
        return jdbc.update("""
                update credit_override set status = 'REVOKED', remaining = 0, revoked_by = :by, revoked_at = :now,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and id = :id and status = 'ACTIVE'
                   and valid_until > now()""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("id", id)
                        .addValue("by", by).addValue("now", Timestamp.from(now))) == 1;
    }

    /**
     * Uses up the customer's live override for a bill of {@code bill} rupees in one statement: it must be ACTIVE, not
     * past valid_until and cover the bill. Empty when none qualifies (nothing changes).
     */
    public Optional<OverrideRow> consume(UUID tenantId, UUID partyId, BigDecimal bill, UUID documentId, UUID by,
            Instant now) {
        return jdbc.query("""
                update credit_override set status = 'USED', remaining = 0, used_at = :now, used_document_id = :doc,
                       used_amount = :bill, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and status = 'ACTIVE' and valid_until > now()
                   and amount >= :bill
             returning id, party_id, amount, valid_until, reason, status, false as expired, granted_by, granted_at,
                       revoked_by, revoked_at, used_at, used_document_id, used_amount""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("bill", bill)
                        .addValue("doc", documentId, Types.OTHER).addValue("by", by)
                        .addValue("now", Timestamp.from(now)),
                (rs, n) -> override(rs)).stream().findFirst();
    }

    // ---------------------------------------------------------------- rows

    private static Customer customer(ResultSet rs) throws SQLException {
        return new Customer(rs.getObject("id", UUID.class), rs.getString("party_type"), rs.getString("code"),
                rs.getString("name"), rs.getBigDecimal("credit_limit"), (Integer) rs.getObject("credit_days"),
                rs.getLong("version"), rs.getBoolean("is_active"), rs.getBoolean("merged"),
                rs.getBigDecimal("opening_balance"), rs.getString("opening_side"), rs.getString("group_name"),
                rs.getBigDecimal("group_limit"), (Integer) rs.getObject("group_days"),
                (Integer) rs.getObject("credit_max_open_bills"), (Integer) rs.getObject("credit_max_bill_age_days"));
    }

    private static OverrideRow override(ResultSet rs) throws SQLException {
        return new OverrideRow(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                rs.getBigDecimal("amount"), rs.getTimestamp("valid_until").toInstant(), rs.getString("reason"),
                rs.getString("status"), rs.getBoolean("expired"), rs.getObject("granted_by", UUID.class),
                rs.getTimestamp("granted_at").toInstant(), rs.getObject("revoked_by", UUID.class),
                instant(rs, "revoked_at"), instant(rs, "used_at"), rs.getObject("used_document_id", UUID.class),
                rs.getBigDecimal("used_amount"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    /** A fresh UUIDv7 for a new override. */
    public static UUID newId() {
        return Uuids.v7();
    }
}
