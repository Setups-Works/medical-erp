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

/** The income-tax and MSME columns of {@code party} (PTY-22, PTY-23), under the RLS tenant. */
@Repository
public class PartyTaxStore {

    public record Row(String partyType, long version, String gstin, boolean merged, String pan, boolean relatedParty,
            boolean tdsApplicable, String tdsSection, String msmeCategory, String udyamNo, Integer agreementDays) {
    }

    /** One MSME supplier, for the payables report. */
    public record Msme(UUID id, String name, String category, String udyamNo, Integer agreementDays) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    private final com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher cipher;

    PartyTaxStore(NamedParameterJdbcTemplate jdbc, com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    public Optional<Row> find(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select party_type, version, gstin, merged_into_id is not null as merged, pan, related_party,
                       tds_applicable, tds_section, msme_category, udyam_no, msme_agreement_days, pan_ciphertext, pan_nonce, pan_wrapped_key, pan_key_id
                  from party where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new Row(rs.getString("party_type"), rs.getLong("version"), rs.getString("gstin"),
                        rs.getBoolean("merged"), rs.getBytes("pan_ciphertext") == null ? rs.getString("pan")
                                : cipher.open(tenantId, partyId, rs.getBytes("pan_ciphertext"), rs.getBytes("pan_nonce"), rs.getBytes("pan_wrapped_key"), rs.getString("pan_key_id")), rs.getBoolean("related_party"),
                        rs.getBoolean("tds_applicable"), rs.getString("tds_section"), rs.getString("msme_category"),
                        rs.getString("udyam_no"), (Integer) rs.getObject("msme_agreement_days"))).stream().findFirst();
    }

    /** False when the version moved on. */
    public boolean set(UUID tenantId, UUID partyId, Row to, long version, UUID by, Instant now) {
        // A PAN is sealed (PLT-36) when a key is set; otherwise it is kept as before and the security page says so.
        var sealed = to.pan() != null && cipher.ready() ? cipher.seal(tenantId, partyId, to.pan()) : null;
        return jdbc.update("""
                update party set pan = :pan, pan_ciphertext = :pc, pan_nonce = :pn, pan_wrapped_key = :pw, pan_key_id = :pk, pan_last4 = :pl, related_party = :related, tds_applicable = :tds, tds_section = :section,
                       msme_category = :category, udyam_no = :udyam, msme_agreement_days = :agreement,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("version", version)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))
                        .addValue("pan", sealed == null ? to.pan() : null, Types.VARCHAR).addValue("related", to.relatedParty())
                        .addValue("pc", sealed == null ? null : sealed.ciphertext(), Types.BINARY).addValue("pn", sealed == null ? null : sealed.nonce(), Types.BINARY).addValue("pw", sealed == null ? null : sealed.wrappedKey(), Types.BINARY)
                        .addValue("pk", sealed == null ? null : sealed.keyId(), Types.VARCHAR).addValue("pl", sealed == null ? null : to.pan().substring(to.pan().length() - 4), Types.CHAR)
                        .addValue("tds", to.tdsApplicable()).addValue("section", to.tdsSection(), Types.VARCHAR)
                        .addValue("category", to.msmeCategory(), Types.VARCHAR).addValue("udyam", to.udyamNo(), Types.VARCHAR)
                        .addValue("agreement", to.agreementDays(), Types.INTEGER)) == 1;
    }

    public Optional<UUID> certificateId(UUID tenantId, UUID partyId) {
        return jdbc.query("select udyam_file_id from party where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> Optional.ofNullable(rs.getObject("udyam_file_id", UUID.class))).stream().findFirst().flatMap(o -> o);
    }

    /** Points the party at its Udyam certificate (or at none). The party's version moves on, like any change. */
    public void setCertificate(UUID tenantId, UUID partyId, UUID fileId, UUID by, Instant now) {
        jdbc.update("""
                update party set udyam_file_id = :file, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("file", fileId, Types.OTHER)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    /** The active suppliers that are micro or small enterprises (those the 45-day rule protects). */
    public List<Msme> protectedSuppliers(UUID tenantId) {
        return jdbc.query("""
                select id, name, msme_category, udyam_no, msme_agreement_days from party
                 where tenant_id = :tenantId and party_type = 'SUPPLIER' and merged_into_id is null
                   and msme_category in ('MICRO', 'SMALL') order by lower(name), id""",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Msme(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("msme_category"),
                        rs.getString("udyam_no"), (Integer) rs.getObject("msme_agreement_days")));
    }
}
