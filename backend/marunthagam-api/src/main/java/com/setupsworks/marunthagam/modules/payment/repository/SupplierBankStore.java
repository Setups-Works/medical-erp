package com.setupsworks.marunthagam.modules.payment.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code party_bank_account} (PTY-01). The ciphertext is written here and never read back by the application. */
@Repository
public class SupplierBankStore {

    private final NamedParameterJdbcTemplate jdbc;

    SupplierBankStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Row(UUID id, String holderName, String ifsc, String bankName, String branchName, String last4,
            Instant updatedAt, long version, String upiId, boolean primary) {
    }

    private static final String COLUMNS = """
            select id, holder_name, ifsc, bank_name, branch_name, account_last4, updated_at, version, upi_id, is_primary
              from party_bank_account where tenant_id = :tenantId and party_id = :partyId """;

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("holder_name"), rs.getString("ifsc"),
                rs.getString("bank_name"), rs.getString("branch_name"), rs.getString("account_last4"),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"), rs.getString("upi_id"),
                rs.getBoolean("is_primary"));
    }

    /** The primary account: the one payments use. */
    public Optional<Row> find(UUID tenantId, UUID partyId) {
        return jdbc.query(COLUMNS + " and is_primary", new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId),
                (rs, n) -> row(rs)).stream().findFirst();
    }

    /** The extra accounts, oldest first. */
    public List<Row> others(UUID tenantId, UUID partyId) {
        return jdbc.query(COLUMNS + " and not is_primary order by created_at, id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId), (rs, n) -> row(rs));
    }

    public Optional<Row> findById(UUID tenantId, UUID partyId, UUID accountId) {
        return jdbc.query(COLUMNS + " and id = :accountId", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("partyId", partyId).addValue("accountId", accountId), (rs, n) -> row(rs)).stream().findFirst();
    }

    public boolean delete(UUID tenantId, UUID partyId, UUID accountId) {
        return jdbc.update("delete from party_bank_account where tenant_id = :tenantId and party_id = :partyId and id = :id and not is_primary",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("id", accountId)) == 1;
    }

    /** Swaps the primary flag; the old primary goes first because only one row per supplier may hold it. */
    public void makePrimary(UUID tenantId, UUID partyId, UUID accountId, UUID userId, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId)
                .addValue("id", accountId).addValue("userId", userId).addValue("now", Timestamp.from(now));
        jdbc.update("""
                update party_bank_account set is_primary = false, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and is_primary """, p);
        jdbc.update("""
                update party_bank_account set is_primary = true, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and id = :id """, p);
    }

    /** Serialises saves for one supplier, so two people can't both add or replace the account unseen. */
    public void lock(UUID tenantId, UUID partyId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "party_bank_account:" + tenantId + ":" + partyId), rs -> null);
    }

    public void insert(UUID tenantId, UUID partyId, Row row, BankAccountCipher.Sealed sealed, UUID userId) {
        jdbc.update("""
                insert into party_bank_account (id, tenant_id, party_id, holder_name, ifsc, bank_name, branch_name,
                        account_ciphertext, account_nonce, account_wrapped_key, key_id, account_last4,
                        upi_id, is_primary, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :holder, :ifsc, :bank, :branch, :ciphertext, :nonce, :wrappedKey,
                        :keyId, :last4, :upi, :primary, :now, :userId, :now, :userId)""", params(tenantId, partyId, row, sealed, userId));
    }

    /** Replaces the account on the supplier's row. The id stays: the encryption is bound to it. */
    public void replace(UUID tenantId, UUID partyId, Row row, BankAccountCipher.Sealed sealed, UUID userId) {
        jdbc.update("""
                update party_bank_account set holder_name = :holder, ifsc = :ifsc, bank_name = :bank,
                       branch_name = :branch, account_ciphertext = :ciphertext, account_nonce = :nonce,
                       account_wrapped_key = :wrappedKey, key_id = :keyId, account_last4 = :last4, upi_id = :upi,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId and is_primary""", params(tenantId, partyId, row, sealed, userId));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID partyId, Row row, BankAccountCipher.Sealed sealed,
            UUID userId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("id", row.id())
                .addValue("holder", row.holderName()).addValue("ifsc", row.ifsc()).addValue("bank", row.bankName())
                .addValue("branch", row.branchName()).addValue("last4", row.last4())
                .addValue("ciphertext", sealed.ciphertext()).addValue("nonce", sealed.nonce())
                .addValue("wrappedKey", sealed.wrappedKey()).addValue("keyId", sealed.keyId())
                .addValue("now", Timestamp.from(row.updatedAt())).addValue("userId", userId)
                .addValue("upi", row.upiId(), Types.VARCHAR).addValue("primary", row.primary());
    }

    /** A bank change waiting for (or past) a second person's decision (PTY-20). The sealed number never leaves the store except to be applied. */
    public record Change(UUID id, UUID partyId, UUID targetAccountId, Long baseVersion, String holderName, String ifsc,
            String bankName, String branchName, String last4, String status, UUID requestedBy, Instant requestedAt,
            BankAccountCipher.Sealed sealed, String kind, String upiId) {
    }

    public void insertChange(UUID tenantId, Change c) {
        jdbc.update("""
                insert into party_bank_change (id, tenant_id, party_id, target_account_id, base_version, holder_name, ifsc,
                        bank_name, branch_name, account_ciphertext, account_nonce, account_wrapped_key, key_id, account_last4,
                        status, requested_by, requested_at, kind, upi_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :target, :base, :holder, :ifsc, :bank, :branch, :ciphertext, :nonce,
                        :wrappedKey, :keyId, :last4, 'PENDING', :by, :now, :kind, :upi, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", c.id()).addValue("tenantId", tenantId).addValue("partyId", c.partyId())
                        .addValue("target", c.targetAccountId()).addValue("base", c.baseVersion(), Types.BIGINT)
                        .addValue("holder", c.holderName()).addValue("ifsc", c.ifsc()).addValue("bank", c.bankName())
                        .addValue("branch", c.branchName()).addValue("ciphertext", c.sealed().ciphertext())
                        .addValue("nonce", c.sealed().nonce()).addValue("wrappedKey", c.sealed().wrappedKey())
                        .addValue("keyId", c.sealed().keyId()).addValue("last4", c.last4())
                        .addValue("by", c.requestedBy()).addValue("now", Timestamp.from(c.requestedAt()))
                        .addValue("kind", c.kind()).addValue("upi", c.upiId(), Types.VARCHAR));
    }

    public Optional<Change> pendingChange(UUID tenantId, UUID partyId) {
        return changes(tenantId, "party_id = :partyId and status = 'PENDING'", new MapSqlParameterSource("partyId", partyId))
                .stream().findFirst();
    }

    public Optional<Change> change(UUID tenantId, UUID partyId, UUID changeId) {
        return changes(tenantId, "party_id = :partyId and id = :changeId",
                new MapSqlParameterSource("partyId", partyId).addValue("changeId", changeId)).stream().findFirst();
    }

    private List<Change> changes(UUID tenantId, String where, MapSqlParameterSource p) {
        return jdbc.query("""
                select id, party_id, target_account_id, base_version, holder_name, ifsc, bank_name, branch_name,
                       account_last4, status, requested_by, requested_at, account_ciphertext, account_nonce,
                       account_wrapped_key, key_id, kind, upi_id
                  from party_bank_change where tenant_id = :tenantId and """ + " " + where,
                p.addValue("tenantId", tenantId),
                (rs, n) -> new Change(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                        rs.getObject("target_account_id", UUID.class), (Long) rs.getObject("base_version"),
                        rs.getString("holder_name"), rs.getString("ifsc"), rs.getString("bank_name"),
                        rs.getString("branch_name"), rs.getString("account_last4"), rs.getString("status"),
                        rs.getObject("requested_by", UUID.class), rs.getTimestamp("requested_at").toInstant(),
                        new BankAccountCipher.Sealed(rs.getBytes("account_ciphertext"), rs.getBytes("account_nonce"),
                                rs.getBytes("account_wrapped_key"), rs.getString("key_id")), rs.getString("kind"), rs.getString("upi_id")));
    }

    /** Closes a waiting change; false if someone else already did. */
    public boolean decide(UUID tenantId, UUID changeId, String status, UUID by, String note, Instant now) {
        return jdbc.update("""
                update party_bank_change set status = :status, decided_by = :by, decided_at = :now, decision_note = :note,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'PENDING'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", changeId).addValue("status", status)
                        .addValue("by", by).addValue("note", note, Types.VARCHAR)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    /** How many party_bank_account rows a party holds (Party merge preview, PTY-31); a merge leaves them where they are. */
    public long countAccounts(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("select count(*) from party_bank_account where tenant_id = :tenantId and party_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId), Long.class);
        return n == null ? 0 : n;
    }
}
