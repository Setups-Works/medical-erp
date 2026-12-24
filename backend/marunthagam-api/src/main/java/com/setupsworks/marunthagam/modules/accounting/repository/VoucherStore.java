package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Vouchers and their entries, and the ledgers they post to, under the caller's RLS tenant. */
@Repository
public class VoucherStore {

    public record Entry(UUID ledgerId, String side, BigDecimal amount) {
    }

    public record Voucher(UUID id, UUID branchId, String narration, BigDecimal total) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    private final com.setupsworks.marunthagam.modules.tenancy.api.PeriodLocks locks;

    VoucherStore(NamedParameterJdbcTemplate jdbc, com.setupsworks.marunthagam.modules.tenancy.api.PeriodLocks locks) {
        this.locks = locks;
        this.jdbc = jdbc;
    }

    /** Per source document, the debit its voucher put on a party's own ledger (0 when none). */
    public java.util.Map<UUID, java.math.BigDecimal> partyDebits(UUID tenantId, String sourceType, String voucherType,
            java.util.Collection<UUID> sourceIds) {
        java.util.Map<UUID, java.math.BigDecimal> out = new java.util.HashMap<>();
        jdbc.query("""
                select v.source_id, coalesce(sum(e.amount) filter (where e.side = 'DR' and l.party_id is not null), 0) as owed
                  from voucher v
                  join voucher_entry e on e.voucher_id = v.id and e.tenant_id = v.tenant_id
                  join ledger_account l on l.id = e.ledger_id and l.tenant_id = e.tenant_id
                 where v.tenant_id = :tenantId and v.source_type = :st and v.voucher_type = :vt and v.source_id in (:ids)
                 group by v.source_id""", new MapSqlParameterSource("tenantId", tenantId).addValue("st", sourceType)
                .addValue("vt", voucherType).addValue("ids", sourceIds), rs -> {
                    out.put(rs.getObject("source_id", UUID.class), rs.getBigDecimal("owed"));
                });
        return out;
    }

    public boolean exists(UUID tenantId, String sourceType, UUID sourceId, String voucherType) {
        return find(tenantId, sourceType, sourceId, voucherType).isPresent();
    }

    public Optional<Voucher> find(UUID tenantId, String sourceType, UUID sourceId, String voucherType) {
        return jdbc.query("""
                select id, branch_id, narration, total from voucher
                 where tenant_id = :tenantId and source_type = :st and source_id = :sid and voucher_type = :vt""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("st", sourceType).addValue("sid", sourceId)
                        .addValue("vt", voucherType),
                (rs, n) -> new Voucher(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("narration"), rs.getBigDecimal("total"))).stream().findFirst();
    }

    public List<Entry> entries(UUID tenantId, UUID voucherId) {
        return jdbc.query("""
                select ledger_id, side, amount from voucher_entry where tenant_id = :tenantId and voucher_id = :id
                 order by line_no""", new MapSqlParameterSource("tenantId", tenantId).addValue("id", voucherId),
                (rs, n) -> new Entry(rs.getObject("ledger_id", UUID.class), rs.getString("side"),
                        rs.getBigDecimal("amount")));
    }

    public UUID insert(UUID tenantId, UUID branchId, String voucherType, LocalDate date, String sourceType,
            UUID sourceId, String narration, List<Entry> entries, UUID userId, Instant now) {
        // Period lock (PLT-23): nothing is posted or back-dated into a locked range, and a reversal of a voucher dated in one is refused too.
        locks.requireOpen(tenantId, branchId, date);
        if (voucherType.endsWith("_REVERSAL")) {
            jdbc.queryForList("select voucher_date from voucher where tenant_id = :tenantId and source_type = :st and source_id = :sid and voucher_type = :vt",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("st", sourceType).addValue("sid", sourceId).addValue("vt", voucherType.substring(0, voucherType.length() - "_REVERSAL".length())), Date.class)
                    .forEach(original -> locks.requireOpen(tenantId, branchId, original.toLocalDate()));
        }
        UUID id = Uuids.v7();
        BigDecimal total = entries.stream().filter(e -> "DR".equals(e.side())).map(Entry::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        jdbc.update("""
                insert into voucher (id, tenant_id, branch_id, voucher_type, voucher_date, source_type, source_id,
                    narration, total, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :vt, :date, :st, :sid, :narr, :total, :now, :by, :now, :by)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("branch", branchId, Types.OTHER)
                        .addValue("vt", voucherType).addValue("date", Date.valueOf(date)).addValue("st", sourceType)
                        .addValue("sid", sourceId).addValue("narr", narration, Types.VARCHAR).addValue("total", total)
                        .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER));
        int line = 1;
        for (Entry e : entries) {
            jdbc.update("""
                    insert into voucher_entry (id, tenant_id, voucher_id, line_no, ledger_id, side, amount)
                    values (:id, :tenantId, :voucher, :line, :ledger, :side, :amount)""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("id", Uuids.v7()).addValue("voucher", id)
                            .addValue("line", line++).addValue("ledger", e.ledgerId()).addValue("side", e.side())
                            .addValue("amount", e.amount()));
        }
        return id;
    }

    /** The tenant's ledger for a system code, made from the reference list the first time; null for an unknown code. */
    public UUID systemLedger(UUID tenantId, String systemCode, UUID userId, Instant now) {
        var found = jdbc.queryForList("select id from ledger_account where tenant_id = :tenantId and system_code = :c",
                new MapSqlParameterSource("tenantId", tenantId).addValue("c", systemCode), UUID.class);
        if (!found.isEmpty()) {
            return found.get(0);
        }
        UUID id = Uuids.v7();
        int made = jdbc.update("""
                insert into ledger_account (id, tenant_id, code, name, kind, system_code, created_at, created_by,
                    updated_at, updated_by)
                select :id, :tenantId, s.system_code, s.name, s.kind, s.system_code, :now, :by, :now, :by
                  from system_ledger s where s.system_code = :c
                on conflict do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("c", systemCode)
                        .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER));
        if (made == 0 && jdbc.queryForList("select 1 from system_ledger where system_code = :c",
                new MapSqlParameterSource("c", systemCode), Integer.class).isEmpty()) {
            return null;
        }
        return jdbc.queryForObject("select id from ledger_account where tenant_id = :tenantId and system_code = :c",
                new MapSqlParameterSource("tenantId", tenantId).addValue("c", systemCode), UUID.class);
    }

    /** The system code of the cash or bank ledger a payment mode settles to; null for an unknown mode. */
    public String modeLedger(UUID tenantId, String modeCode) {
        return jdbc.queryForList("select ledger_system_code from payment_mode where tenant_id = :tenantId and code = :c",
                new MapSqlParameterSource("tenantId", tenantId).addValue("c", modeCode), String.class).stream().findFirst()
                .orElse(null);
    }

    /** The supplier's own ledger (a liability), made the first time they are posted. */
    public UUID partyLedger(UUID tenantId, UUID partyId, String code, String name, UUID userId, Instant now) {
        return partyLedger(tenantId, partyId, code, name, "LIABILITY", userId, now);
    }

    /** A party's own ledger of a given kind: a supplier's is a liability, a customer's an asset (what they owe us). */
    public UUID partyLedger(UUID tenantId, UUID partyId, String code, String name, String kind, UUID userId, Instant now) {
        var found = jdbc.queryForList("select id from ledger_account where tenant_id = :tenantId and party_id = :p",
                new MapSqlParameterSource("tenantId", tenantId).addValue("p", partyId), UUID.class);
        if (!found.isEmpty()) {
            return found.get(0);
        }
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into ledger_account (id, tenant_id, code, name, kind, party_id, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :kind, :p, :now, :by, :now, :by)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", code)
                        .addValue("name", name).addValue("kind", kind).addValue("p", partyId).addValue("now", Timestamp.from(now))
                        .addValue("by", userId, Types.OTHER));
        return id;
    }
}
