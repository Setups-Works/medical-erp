package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** A licence row's scan, and the expiry reminders already sent (PTY-19). */
@Repository
public class PartyLicenceStore {

    private final NamedParameterJdbcTemplate jdbc;

    PartyLicenceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Scanned(UUID licenceId, String partyType, String partyName, String number, UUID scanFileId,
            boolean merged) {
    }

    public record Expiring(UUID licenceId, UUID partyId, String partyType, String partyName, String number,
            LocalDate validTo) {
    }

    public Optional<Scanned> find(UUID tenantId, UUID partyId, UUID licenceId) {
        return jdbc.query("""
                select l.id, p.party_type, p.name, l.number, l.scan_file_id, p.merged_into_id is not null as merged
                  from party_licence l join party p on p.id = l.party_id and p.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.party_id = :partyId and l.id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId).addValue("id", licenceId),
                (rs, n) -> new Scanned(rs.getObject("id", UUID.class), rs.getString("party_type"), rs.getString("name"),
                        rs.getString("number"), rs.getObject("scan_file_id", UUID.class), rs.getBoolean("merged")))
                .stream().findFirst();
    }

    public void setScan(UUID tenantId, UUID licenceId, UUID fileId, UUID userId, Instant now) {
        jdbc.update("update party_licence set scan_file_id = :fileId, updated_at = :now, updated_by = :userId "
                + "where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", licenceId).addValue("fileId", fileId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Licences of active parties that run out between {@code today} and {@code until}. */
    public List<Expiring> expiring(UUID tenantId, LocalDate today, LocalDate until) {
        return jdbc.query("""
                select l.id, l.party_id, p.party_type, p.name, l.number, l.valid_to
                  from party_licence l join party p on p.id = l.party_id and p.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and p.is_active and l.valid_to between :today and :until
                 order by l.valid_to, l.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("today", Date.valueOf(today))
                        .addValue("until", Date.valueOf(until)),
                (rs, n) -> new Expiring(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                        rs.getString("party_type"), rs.getString("name"), rs.getString("number"),
                        rs.getDate("valid_to").toLocalDate()));
    }

    /** True the first time: this reminder of this expiry date has not been sent before. */
    public boolean claimReminder(UUID tenantId, UUID licenceId, LocalDate validTo, int daysBefore, Instant now) {
        return jdbc.update("""
                insert into party_licence_reminder (tenant_id, licence_id, valid_to, days_before, sent_at)
                values (:tenantId, :id, :validTo, :days, :now) on conflict do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", licenceId)
                        .addValue("validTo", Date.valueOf(validTo)).addValue("days", daysBefore)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    /** Every active business; read as the system (RLS bypassed) by the nightly job only. */
    public List<UUID> activeTenantIds() {
        return jdbc.getJdbcOperations().query("select id from tenant where status = 'ACTIVE' order by id",
                (rs, n) -> rs.getObject("id", UUID.class));
    }
}
