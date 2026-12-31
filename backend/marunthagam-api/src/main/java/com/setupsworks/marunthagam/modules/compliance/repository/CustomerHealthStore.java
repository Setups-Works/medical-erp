package com.setupsworks.marunthagam.modules.compliance.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code customer_health} and its access log (PTY-02). Only ciphertext is stored. */
@Repository
public class CustomerHealthStore {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerHealthStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Row(UUID id, byte[] ciphertext, byte[] nonce, byte[] wrappedKey, String keyId, long version,
            Instant consentAt, String consentVersion) {
    }

    public Optional<Row> find(UUID tenantId, UUID partyId) {
        List<Row> rows = jdbc.query("""
                select id, payload_ciphertext, payload_nonce, wrapped_data_key, wrapping_key_id, version, consent_at,
                       consent_version
                  from customer_health where tenant_id = :tenantId and party_id = :partyId""", key(tenantId, partyId),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getBytes("payload_ciphertext"),
                        rs.getBytes("payload_nonce"), rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"),
                        rs.getLong("version"),
                        rs.getTimestamp("consent_at") == null ? null : rs.getTimestamp("consent_at").toInstant(),
                        rs.getString("consent_version")));
        return rows.stream().findFirst();
    }

    /** Who has a profile, never what is in it. */
    public List<UUID> withProfile(UUID tenantId) {
        return jdbc.queryForList("select party_id from customer_health where tenant_id = :tenantId", Map.of("tenantId", tenantId), UUID.class);
    }

    public List<Map<String, Object>> genders() {
        return jdbc.queryForList(
                "select code, label from lookup_option where list_code = 'gender' and active order by sort_order", Map.of());
    }

    public void lock(UUID tenantId, UUID partyId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "customer_health:" + tenantId + ":" + partyId), rs -> null);
    }

    /** The wording of each consent version, newest last (an option list, never code). */
    public List<Map<String, Object>> consentTexts() {
        return jdbc.queryForList(
                "select code, label from lookup_option where list_code = 'patient_consent' and active order by sort_order", Map.of());
    }

    /** Erases the profile (consent withdrawn). The access log stays. */
    public void erase(UUID tenantId, UUID partyId) {
        jdbc.update("delete from customer_health where tenant_id = :tenantId and party_id = :partyId", key(tenantId, partyId));
    }

    /** {@code consentVersion} is set only when consent is given now; an existing consent is kept as it was. */
    public void save(UUID tenantId, UUID partyId, UUID id, PatientVaultCipher.Sealed sealed, String consentVersion,
            UUID userId, Instant now) {
        jdbc.update("""
                insert into customer_health (id, tenant_id, party_id, payload_ciphertext, payload_nonce,
                        wrapped_data_key, wrapping_key_id, consent_at, consent_by, consent_version, created_at,
                        created_by, updated_at, updated_by)
                values (:id, :tenantId, :partyId, :ciphertext, :nonce, :wrappedKey, :keyId,
                        case when cast(:consentVersion as varchar) is null then null else cast(:now as timestamptz) end,
                        case when cast(:consentVersion as varchar) is null then null else cast(:userId as uuid) end,
                        :consentVersion, :now, :userId, :now, :userId)
                on conflict (tenant_id, party_id) do update set payload_ciphertext = excluded.payload_ciphertext,
                        payload_nonce = excluded.payload_nonce, wrapped_data_key = excluded.wrapped_data_key,
                        wrapping_key_id = excluded.wrapping_key_id,
                        consent_at = coalesce(customer_health.consent_at, excluded.consent_at),
                        consent_by = coalesce(customer_health.consent_by, excluded.consent_by),
                        consent_version = coalesce(customer_health.consent_version, excluded.consent_version),
                        updated_at = excluded.updated_at,
                        updated_by = excluded.updated_by, version = customer_health.version + 1""",
                key(tenantId, partyId).addValue("id", id).addValue("ciphertext", sealed.ciphertext())
                        .addValue("nonce", sealed.nonce()).addValue("wrappedKey", sealed.wrappedKey())
                        .addValue("keyId", sealed.keyId()).addValue("consentVersion", consentVersion, java.sql.Types.VARCHAR)
                        .addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    public void recordAccess(UUID tenantId, UUID partyId, UUID actorId, String purpose, Instant now) {
        jdbc.update("""
                insert into customer_health_access (id, tenant_id, party_id, actor_id, purpose, accessed_at)
                values (:id, :tenantId, :partyId, :actorId, :purpose, :now)""",
                key(tenantId, partyId).addValue("id", Uuids.v7()).addValue("actorId", actorId)
                        .addValue("purpose", purpose).addValue("now", Timestamp.from(now)));
    }

    private static MapSqlParameterSource key(UUID tenantId, UUID partyId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId);
    }

    /** How many customer_health rows a party holds (Party merge preview, PTY-31); a merge leaves them where they are. */
    public long countNotes(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("select count(*) from customer_health where tenant_id = :tenantId and party_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId), Long.class);
        return n == null ? 0 : n;
    }
}
