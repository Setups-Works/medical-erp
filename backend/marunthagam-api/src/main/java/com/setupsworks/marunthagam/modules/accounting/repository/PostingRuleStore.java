package com.setupsworks.marunthagam.modules.accounting.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posting rules (ACX-17): the platform's defaults, the business's own rules and the lookup of the rule in force on a date. Plain JDBC under RLS. */
@Repository
public class PostingRuleStore {

    public record EventRow(String code, String label, String note) {
    }

    public record RoleRow(String event, String role, String label, String allowedKinds) {
    }

    /** A rule row from either source: own (id set) or the platform default (id null). */
    public record RuleRow(UUID id, String event, String role, String ledgerCode, LocalDate from, boolean own) {
    }

    public record LedgerChoice(String code, String name, String kind) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PostingRuleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    public List<EventRow> events() {
        return jdbc.query("select event_code, label, note from posting_event order by sort_order", (rs, n) -> new EventRow(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    public List<RoleRow> roles() {
        return jdbc.query("select event_code, role_code, label, allowed_kinds from posting_role order by event_code, sort_order", (rs, n) -> new RoleRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    public Optional<RoleRow> role(String event, String role) {
        return jdbc.query("select event_code, role_code, label, allowed_kinds from posting_role where event_code = :e and role_code = :r", new MapSqlParameterSource("e", event).addValue("r", role),
                (rs, n) -> new RoleRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4))).stream().findFirst();
    }

    public Optional<LedgerChoice> systemLedger(String code) {
        return jdbc.query("select system_code, name, kind from system_ledger where system_code = :c", new MapSqlParameterSource("c", code), (rs, n) -> new LedgerChoice(rs.getString(1), rs.getString(2), rs.getString(3))).stream().findFirst();
    }

    public List<LedgerChoice> systemLedgers() {
        return jdbc.query("select system_code, name, kind from system_ledger order by sort_order, name", (rs, n) -> new LedgerChoice(rs.getString(1), rs.getString(2), rs.getString(3)));
    }

    /** Every rule of both sources, oldest first: the page shows the one in force, the coming ones and the history. */
    public List<RuleRow> rules(UUID tenantId) {
        return jdbc.query("""
                select null::uuid as id, event_code, role_code, ledger_system_code, effective_from, false as own from system_posting_rule
                union all
                select id, event_code, role_code, ledger_system_code, effective_from, true from posting_rule where tenant_id = :tenantId
                order by event_code, role_code, effective_from, own""", tenant(tenantId),
                (rs, n) -> new RuleRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), rs.getBoolean(6)));
    }

    /** The system ledger code of the rule in force on the date: the latest start not after it, the business's own winning a tie; empty when none applies. */
    public Optional<String> codeOn(UUID tenantId, String event, String role, LocalDate on) {
        return jdbc.queryForList("""
                select code from (
                  select ledger_system_code as code, effective_from, 1 as pri from posting_rule where tenant_id = :tenantId and event_code = :e and role_code = :r and effective_from <= :on
                  union all
                  select ledger_system_code, effective_from, 2 from system_posting_rule where event_code = :e and role_code = :r and effective_from <= :on) x
                order by effective_from desc, pri limit 1""", tenant(tenantId).addValue("e", event).addValue("r", role).addValue("on", Date.valueOf(on)), String.class).stream().findFirst();
    }

    public Optional<RuleRow> own(UUID tenantId, UUID id) {
        return jdbc.query("select id, event_code, role_code, ledger_system_code, effective_from, true from posting_rule where tenant_id = :tenantId and id = :id", tenant(tenantId).addValue("id", id),
                (rs, n) -> new RuleRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), true)).stream().findFirst();
    }

    public boolean ownExists(UUID tenantId, String event, String role, LocalDate from) {
        Long n = jdbc.queryForObject("select count(*) from posting_rule where tenant_id = :tenantId and event_code = :e and role_code = :r and effective_from = :f",
                tenant(tenantId).addValue("e", event).addValue("r", role).addValue("f", Date.valueOf(from)), Long.class);
        return n != null && n > 0;
    }

    public UUID insert(UUID tenantId, String event, String role, String ledger, LocalDate from, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into posting_rule (id, tenant_id, event_code, role_code, ledger_system_code, effective_from, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :e, :r, :l, :f, :now, :u, :now, :u)""",
                tenant(tenantId).addValue("id", id).addValue("e", event).addValue("r", role).addValue("l", ledger).addValue("f", Date.valueOf(from)).addValue("now", Timestamp.from(now)).addValue("u", userId));
        return id;
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from posting_rule where tenant_id = :tenantId and id = :id", tenant(tenantId).addValue("id", id));
    }
}
