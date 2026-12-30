package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher.Sealed;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The business's GSP / IRP account (gsp_connection, V202612303100). */
@Repository
public class GspStore {

    private final JdbcTemplate jdbc;

    GspStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Connection(String einvoiceUrl, String ewayUrl, String authHeader, byte[] secretCipher, byte[] secretNonce, byte[] wrappedKey,
            String keyId, Instant lastOkAt, String lastError, Instant lastErrorAt, long version,
            String cancelUrl, List<String> extraHeaders) {
    }

    public Optional<Connection> find(UUID tenant) {
        return jdbc.query("select * from gsp_connection where tenant_id = ?", (rs, n) -> new Connection(rs.getString("einvoice_url"), rs.getString("eway_url"),
                rs.getString("auth_header"), rs.getBytes("secret_cipher"), rs.getBytes("secret_nonce"), rs.getBytes("wrapped_data_key"),
                rs.getString("wrapping_key_id"), instant(rs.getTimestamp("last_ok_at")), rs.getString("last_error"), instant(rs.getTimestamp("last_error_at")),
                rs.getLong("version"),
                rs.getString("cancel_url"), List.of((String[]) rs.getArray("extra_headers").getArray())), tenant).stream().findFirst();
    }

    public void save(UUID tenant, String einvoiceUrl, String ewayUrl, String cancelUrl, String authHeader, List<String> extraHeaders, Sealed secret, UUID by, Instant now) {
        Timestamp at = Timestamp.from(now);
        jdbc.update("""
                insert into gsp_connection (tenant_id, einvoice_url, eway_url, auth_header, secret_cipher, secret_nonce, wrapped_data_key, wrapping_key_id,
                    created_at, created_by, updated_at, updated_by, cancel_url, extra_headers) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::text[])
                on conflict (tenant_id) do update set einvoice_url = excluded.einvoice_url, eway_url = excluded.eway_url, auth_header = excluded.auth_header,
                    secret_cipher = excluded.secret_cipher, secret_nonce = excluded.secret_nonce, wrapped_data_key = excluded.wrapped_data_key,
                    wrapping_key_id = excluded.wrapping_key_id, last_ok_at = null, last_error = null, last_error_at = null,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                    cancel_url = excluded.cancel_url, extra_headers = excluded.extra_headers, version = gsp_connection.version + 1""",
                tenant, einvoiceUrl, ewayUrl, authHeader, secret.ciphertext(), secret.nonce(), secret.wrappedKey(), secret.keyId(), at, by, at, by, cancelUrl,
                "{" + String.join(",", extraHeaders) + "}");
    }

    /** {@code error} null records a success; the earlier error stays visible only until then. */
    public void outcome(UUID tenant, String error, Instant now) {
        Timestamp at = Timestamp.from(now);
        if (error == null) {
            jdbc.update("update gsp_connection set last_ok_at = ?, last_error = null, last_error_at = null where tenant_id = ?", at, tenant);
        } else {
            jdbc.update("update gsp_connection set last_error = ?, last_error_at = ? where tenant_id = ?", error, at, tenant);
        }
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
