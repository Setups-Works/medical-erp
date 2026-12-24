package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Array;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code party_reminder_rule} and {@code party_reminder_sent} (PTY-21), under the RLS tenant. */
@Repository
public class PartyReminderStore {

    public record RuleRow(UUID partyId, List<Integer> daysBefore, boolean viaInApp, boolean viaSms, boolean viaEmail,
            boolean viaWhatsapp, boolean whatsappOptIn, Integer overdueEveryDays, long version) {
    }

    public record Party(String type, String name, String phone, String email, boolean merged) {
    }

    public record Enabled(UUID partyId, String type, String name, List<Integer> daysBefore, Integer overdueEveryDays) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PartyReminderStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Party> party(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select party_type, name, phone, merged_into_id is not null as merged,
                       (select c.email from party_contact c where c.tenant_id = party.tenant_id and c.party_id = party.id
                           and c.contact_type = 'PRIMARY' and c.email is not null limit 1) as email
                  from party where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new Party(rs.getString("party_type"), rs.getString("name"), rs.getString("phone"),
                        rs.getString("email"), rs.getBoolean("merged"))).stream().findFirst();
    }

    public Optional<RuleRow> find(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select party_id, days_before, via_in_app, via_sms, via_email, via_whatsapp, whatsapp_opt_in, overdue_every_days, version
                  from party_reminder_rule
                 where tenant_id = :tenantId and party_id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new RuleRow(partyId, days(rs.getArray("days_before")), rs.getBoolean("via_in_app"),
                        rs.getBoolean("via_sms"), rs.getBoolean("via_email"), rs.getBoolean("via_whatsapp"),
                        rs.getBoolean("whatsapp_opt_in"), (Integer) rs.getObject("overdue_every_days"), rs.getLong("version"))).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID partyId, RuleRow r, UUID by, Instant now) {
        jdbc.update("""
                insert into party_reminder_rule (tenant_id, party_id, days_before, via_in_app, via_sms, via_email, via_whatsapp,
                        whatsapp_opt_in, overdue_every_days, created_at, created_by, updated_at, updated_by)
                values (:tenantId, :id, cast(:days as integer[]), :inApp, :sms, :email, :whatsapp, :optIn, :overdue,
                        :now, :by, :now, :by)""",
                params(tenantId, partyId, r, by, now));
    }

    /** False when the version moved on. */
    public boolean update(UUID tenantId, UUID partyId, RuleRow r, long version, UUID by, Instant now) {
        return jdbc.update("""
                update party_reminder_rule set days_before = cast(:days as integer[]), via_in_app = :inApp, via_sms = :sms,
                       via_email = :email, via_whatsapp = :whatsapp, whatsapp_opt_in = :optIn, overdue_every_days = :overdue,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and party_id = :id and version = :version""",
                params(tenantId, partyId, r, by, now).addValue("version", version)) == 1;
    }

    public boolean delete(UUID tenantId, UUID partyId, long version) {
        return jdbc.update("delete from party_reminder_rule where tenant_id = :tenantId and party_id = :id and version = :version",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("version", version)) == 1;
    }

    /** Rules of parties that are still in use (not merged away, active). */
    public List<Enabled> enabled(UUID tenantId) {
        return jdbc.query("""
                select r.party_id, p.party_type, p.name, r.days_before, r.overdue_every_days
                  from party_reminder_rule r join party p on p.id = r.party_id and p.tenant_id = r.tenant_id
                 where r.tenant_id = :tenantId and p.merged_into_id is null and p.is_active
                   and cardinality(r.days_before) > 0
                 order by lower(p.name), p.id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Enabled(rs.getObject("party_id", UUID.class), rs.getString("party_type"),
                        rs.getString("name"), days(rs.getArray("days_before")), (Integer) rs.getObject("overdue_every_days")));
    }

    /** True the first time a reminder is claimed for this bill, due date and day; false if it was sent before. */
    public boolean claim(UUID tenantId, UUID partyId, UUID docId, LocalDate due, int daysBefore, Instant now) {
        return jdbc.update("""
                insert into party_reminder_sent (tenant_id, party_id, doc_id, due_date, days_before, sent_at)
                values (:tenantId, :party, :doc, :due, :days, :now) on conflict do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("party", partyId).addValue("doc", docId)
                        .addValue("due", java.sql.Date.valueOf(due)).addValue("days", daysBefore)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    public List<UUID> tenantsWithRules() {
        return jdbc.query("select distinct tenant_id from party_reminder_rule", (rs, n) -> rs.getObject(1, UUID.class));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID partyId, RuleRow r, UUID by, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId)
                .addValue("days", "{" + String.join(",", r.daysBefore().stream().map(String::valueOf).toList()) + "}")
                .addValue("inApp", r.viaInApp()).addValue("sms", r.viaSms()).addValue("email", r.viaEmail())
                .addValue("whatsapp", r.viaWhatsapp()).addValue("optIn", r.whatsappOptIn())
                .addValue("overdue", r.overdueEveryDays(), Types.INTEGER).addValue("by", by, Types.OTHER)
                .addValue("now", Timestamp.from(now));
    }

    private static List<Integer> days(Array a) throws java.sql.SQLException {
        return Arrays.stream((Integer[]) a.getArray()).sorted().toList();
    }
}
