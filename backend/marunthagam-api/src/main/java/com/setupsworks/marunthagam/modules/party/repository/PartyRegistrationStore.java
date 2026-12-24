package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Party registration links and what parties submitted through them (PTY-33). Every statement names the tenant, except the public token lookup. */
@Repository
public class PartyRegistrationStore {

    public record Row(UUID id, UUID tenantId, String recipientName, String recipientEmail, String kind, String note,
            String status, Instant expiresAt, String payload, String submittedName, String submittedGstin,
            Instant submittedAt, Instant reviewedAt, String rejectReason, UUID partyId, UUID createdBy, Instant createdAt,
            long version) {
    }

    private static final String COLUMNS = """
            id, tenant_id, recipient_name, recipient_email, kind, note, status, expires_at, payload::text as payload,
            submitted_name, submitted_gstin, submitted_at, reviewed_at, reject_reason, party_id, created_by, created_at, version""";

    private final NamedParameterJdbcTemplate jdbc;

    PartyRegistrationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID tenantId, UUID id, String tokenHash, String name, String email, String kind, String note,
            Instant expiresAt, UUID by, Instant now) {
        jdbc.update("""
                insert into party_registration (id, tenant_id, token_hash, recipient_name, recipient_email, kind, note, status,
                    expires_at, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :hash, :name, :email, :kind, :note, 'SENT', :exp, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("hash", tokenHash).addValue("name", name)
                        .addValue("email", email).addValue("kind", kind).addValue("note", note)
                        .addValue("exp", Timestamp.from(expiresAt)).addValue("by", by, Types.OTHER)
                        .addValue("now", Timestamp.from(now)));
    }

    /** The public lookup: by the token's hash, across businesses (the caller runs with the RLS bypass and then as that business). */
    public Optional<Row> byTokenHash(String hash, boolean forUpdate) {
        return jdbc.query("select " + COLUMNS + " from party_registration where token_hash = :h" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("h", hash), (rs, n) -> row(rs)).stream().findFirst();
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query("select " + COLUMNS + " from party_registration where tenant_id = :t and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> row(rs)).stream().findFirst();
    }

    /** "Expired" is not stored: it is SENT past its end, worked out with the clock in the statement. */
    private static final String EFFECTIVE = "(case when status = 'SENT' and expires_at <= :now then 'EXPIRED' else status end)";

    private static String where(String status, String like, MapSqlParameterSource p, Instant now) {
        p.addValue("now", Timestamp.from(now));
        StringBuilder w = new StringBuilder();
        if (status != null) {
            w.append(" and ").append(EFFECTIVE).append(" = :status");
            p.addValue("status", status);
        }
        if (like != null) {
            w.append(" and (lower(recipient_name) like :like escape '\\' or lower(coalesce(submitted_name, '')) like :like escape '\\'"
                    + " or lower(coalesce(submitted_gstin, '')) like :like escape '\\')");
            p.addValue("like", like);
        }
        return w.toString();
    }

    public long count(UUID tenantId, String status, String like, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*) from party_registration where tenant_id = :t" + where(status, like, p, now), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(UUID tenantId, String status, String like, Instant now, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("offset", offset).addValue("size", size);
        return jdbc.query("select " + COLUMNS + " from party_registration where tenant_id = :t" + where(status, like, p, now)
                + " order by created_at desc, id desc offset :offset limit :size", p, (rs, n) -> row(rs));
    }

    public List<String[]> counts(UUID tenantId, Instant now) {
        return jdbc.query("select " + EFFECTIVE + " as st, count(*) as n from party_registration where tenant_id = :t group by 1",
                new MapSqlParameterSource("t", tenantId).addValue("now", Timestamp.from(now)),
                (rs, n) -> new String[] { rs.getString("st"), rs.getString("n") });
    }

    /** Keeps what the party submitted; false when the link was not waiting for it any more. */
    public boolean submit(UUID tenantId, UUID id, String payloadJson, String name, String gstin, Instant now) {
        return jdbc.update("""
                update party_registration set status = 'PENDING', payload = cast(:payload as jsonb), submitted_name = :name,
                       submitted_gstin = :gstin, submitted_at = :now, updated_at = :now, version = version + 1
                 where tenant_id = :t and id = :id and status = 'SENT' and expires_at > :now""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("payload", payloadJson)
                        .addValue("name", name).addValue("gstin", gstin).addValue("now", Timestamp.from(now))) == 1;
    }

    public boolean revoke(UUID tenantId, UUID id, long version, UUID by, Instant now) {
        return jdbc.update("""
                update party_registration set status = 'REVOKED', updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status in ('SENT', 'PENDING')""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    public boolean approve(UUID tenantId, UUID id, long version, UUID partyId, UUID by, Instant now) {
        return jdbc.update("""
                update party_registration set status = 'APPROVED', party_id = :party, reviewed_at = :now, reviewed_by = :by,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'PENDING'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("party", partyId)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    public boolean reject(UUID tenantId, UUID id, long version, String reason, UUID by, Instant now) {
        return jdbc.update("""
                update party_registration set status = 'REJECTED', reject_reason = :reason, reviewed_at = :now, reviewed_by = :by,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'PENDING'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("reason", reason)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("recipient_name"),
                rs.getString("recipient_email"), rs.getString("kind"), rs.getString("note"), rs.getString("status"),
                rs.getTimestamp("expires_at").toInstant(), rs.getString("payload"), rs.getString("submitted_name"),
                rs.getString("submitted_gstin"), instant(rs.getTimestamp("submitted_at")), instant(rs.getTimestamp("reviewed_at")),
                rs.getString("reject_reason"), rs.getObject("party_id", UUID.class), rs.getObject("created_by", UUID.class),
                rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
