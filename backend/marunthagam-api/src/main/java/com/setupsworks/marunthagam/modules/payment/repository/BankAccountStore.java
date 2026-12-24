package com.setupsworks.marunthagam.modules.payment.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher.Sealed;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code bank_account} rows: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class BankAccountStore {

    private static final String COLUMNS = "id, holder_name, ifsc, bank_name, branch_name, account_last4, is_active, updated_at, version";

    public record Row(UUID id, String holderName, String ifsc, String bankName, String branchName, String last4,
            boolean active, Instant updatedAt, long version) {
    }

    public record Candidate(UUID id, Sealed sealed) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    BankAccountStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One transaction at a time per business may add an account, so the duplicate check cannot race. */
    public void lockForAdd(UUID tenantId) {
        jdbc.query("select pg_advisory_xact_lock(hashtext(:key))",
                new MapSqlParameterSource("key", "bank_account:" + tenantId), rs -> {
                });
    }

    /** Encrypted numbers that could be the same account (same IFSC and last four digits). */
    public List<Candidate> candidates(UUID tenantId, String ifsc, String last4) {
        return jdbc.query("""
                select id, account_ciphertext, account_nonce, account_wrapped_key, key_id from bank_account
                 where tenant_id = :tenantId and ifsc = :ifsc and account_last4 = :last4""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ifsc", ifsc).addValue("last4", last4),
                (rs, n) -> new Candidate(rs.getObject("id", UUID.class), new Sealed(rs.getBytes("account_ciphertext"),
                        rs.getBytes("account_nonce"), rs.getBytes("account_wrapped_key"), rs.getString("key_id"))));
    }

    public void insert(UUID tenantId, Row row, Sealed sealed, UUID userId, Instant now) {
        jdbc.update("""
                insert into bank_account (id, tenant_id, holder_name, ifsc, bank_name, branch_name, account_ciphertext,
                    account_nonce, account_wrapped_key, key_id, account_last4, is_active, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :tenantId, :holder, :ifsc, :bank, :branch, :ciphertext, :nonce, :wrapped, :keyId, :last4,
                    true, :now, :user, :now, :user)""",
                new MapSqlParameterSource("id", row.id()).addValue("tenantId", tenantId)
                        .addValue("holder", row.holderName()).addValue("ifsc", row.ifsc())
                        .addValue("bank", row.bankName()).addValue("branch", row.branchName())
                        .addValue("ciphertext", sealed.ciphertext()).addValue("nonce", sealed.nonce())
                        .addValue("wrapped", sealed.wrappedKey()).addValue("keyId", sealed.keyId())
                        .addValue("last4", row.last4()).addValue("now", Timestamp.from(now))
                        .addValue("user", userId, java.sql.Types.OTHER));
    }

    public void update(UUID tenantId, UUID id, String holderName, boolean active, UUID userId, Instant now) {
        jdbc.update("""
                update bank_account set holder_name = :holder, is_active = :active, updated_at = :now,
                       updated_by = :user, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("holder", holderName)
                        .addValue("active", active).addValue("now", Timestamp.from(now))
                        .addValue("user", userId, java.sql.Types.OTHER));
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query("select " + COLUMNS + " from bank_account where tenant_id = :tenantId and id = :id"
                + (lock ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), BankAccountStore::row).stream()
                .findFirst();
    }

    public long count(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from bank_account where tenant_id = :tenantId",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    /** Active accounts first, then by holder name; ties by id so pages never overlap. */
    public List<Row> page(UUID tenantId, long offset, int limit) {
        return jdbc.query("select " + COLUMNS + " from bank_account where tenant_id = :tenantId "
                + "order by is_active desc, lower(holder_name), id offset :offset limit :limit",
                new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset).addValue("limit", limit),
                BankAccountStore::row);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("holder_name"), rs.getString("ifsc"),
                rs.getString("bank_name"), rs.getString("branch_name"), rs.getString("account_last4"),
                rs.getBoolean("is_active"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }
}
