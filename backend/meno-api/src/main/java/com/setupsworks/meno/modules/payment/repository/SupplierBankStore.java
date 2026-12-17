package com.setupsworks.meno.modules.payment.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.modules.payment.domain.BankAccountCipher;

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
            Instant updatedAt, long version) {
    }

    public Optional<Row> find(UUID tenantId, UUID partyId) {
        List<Row> rows = jdbc.query("""
                select id, holder_name, ifsc, bank_name, branch_name, account_last4, updated_at, version
                  from party_bank_account where tenant_id = :tenantId and party_id = :partyId""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("holder_name"), rs.getString("ifsc"),
                        rs.getString("bank_name"), rs.getString("branch_name"), rs.getString("account_last4"),
                        rs.getTimestamp("updated_at").toInstant(), rs.getLong("version")));
        return rows.stream().findFirst();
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
                        created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :holder, :ifsc, :bank, :branch, :ciphertext, :nonce, :wrappedKey,
                        :keyId, :last4, :now, :userId, :now, :userId)""", params(tenantId, partyId, row, sealed, userId));
    }

    /** Replaces the account on the supplier's row. The id stays: the encryption is bound to it. */
    public void replace(UUID tenantId, UUID partyId, Row row, BankAccountCipher.Sealed sealed, UUID userId) {
        jdbc.update("""
                update party_bank_account set holder_name = :holder, ifsc = :ifsc, bank_name = :bank,
                       branch_name = :branch, account_ciphertext = :ciphertext, account_nonce = :nonce,
                       account_wrapped_key = :wrappedKey, key_id = :keyId, account_last4 = :last4,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and party_id = :partyId""", params(tenantId, partyId, row, sealed, userId));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID partyId, Row row, BankAccountCipher.Sealed sealed,
            UUID userId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("id", row.id())
                .addValue("holder", row.holderName()).addValue("ifsc", row.ifsc()).addValue("bank", row.bankName())
                .addValue("branch", row.branchName()).addValue("last4", row.last4())
                .addValue("ciphertext", sealed.ciphertext()).addValue("nonce", sealed.nonce())
                .addValue("wrappedKey", sealed.wrappedKey()).addValue("keyId", sealed.keyId())
                .addValue("now", Timestamp.from(row.updatedAt())).addValue("userId", userId);
    }

    /** How many party_bank_account rows a party holds (Party merge preview, PTY-31); a merge leaves them where they are. */
    public long countAccounts(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("select count(*) from party_bank_account where tenant_id = :tenantId and party_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId), Long.class);
        return n == null ? 0 : n;
    }
}
