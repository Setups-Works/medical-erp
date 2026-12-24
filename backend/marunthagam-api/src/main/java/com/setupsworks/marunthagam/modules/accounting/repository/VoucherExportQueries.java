package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted vouchers with their ledgers, as an outside accounts package needs them. */
@Repository
public class VoucherExportQueries {

    public record Ledger(UUID id, String name, String kind, String groupCode, String nature, boolean grossProfit,
            String partyType) {
    }

    public record Line(UUID ledgerId, String side, BigDecimal amount) {
    }

    public record Voucher(UUID id, String type, LocalDate date, String narration, List<Line> lines) {
    }

    private final JdbcTemplate jdbc;

    public VoucherExportQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Ledger> ledgers(UUID tenantId) {
        return jdbc.query("""
                select a.id, a.name, a.kind, g.system_code as group_code, g.nature, g.affects_gross_profit,
                       p.party_type
                  from ledger_account a
                  left join ledger_group g on g.id = a.group_id and g.tenant_id = a.tenant_id
                  left join party p on p.id = a.party_id and p.tenant_id = a.tenant_id
                 where a.tenant_id = ? order by lower(a.name)""",
                (rs, i) -> new Ledger(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("kind"),
                        rs.getString("group_code"), rs.getString("nature"), rs.getBoolean("affects_gross_profit"),
                        rs.getString("party_type")),
                tenantId);
    }

    public List<Voucher> vouchers(UUID tenantId, LocalDate from, LocalDate to, boolean onlyUnsynced, int limit) {
        String unsynced = onlyUnsynced ? """
                 and not exists (select 1 from zoho_synced_voucher z
                         where z.tenant_id = v.tenant_id and z.voucher_id = v.id)""" : "";
        Map<UUID, Voucher> out = new LinkedHashMap<>();
        jdbc.query("select v.id, v.voucher_type, v.voucher_date, v.narration, e.ledger_id, e.side, e.amount"
                + " from (select * from voucher v where v.tenant_id = ? and v.voucher_date between ? and ?"
                + unsynced + " order by v.voucher_date, v.id limit ?) v"
                + " join voucher_entry e on e.voucher_id = v.id and e.tenant_id = v.tenant_id"
                + " order by v.voucher_date, v.id, e.line_no", rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    Voucher voucher = out.get(id);
                    if (voucher == null) {
                        voucher = new Voucher(id, rs.getString("voucher_type"),
                                rs.getObject("voucher_date", LocalDate.class), rs.getString("narration"),
                                new ArrayList<>());
                        out.put(id, voucher);
                    }
                    voucher.lines().add(new Line(rs.getObject("ledger_id", UUID.class), rs.getString("side"),
                            rs.getBigDecimal("amount")));
                }, tenantId, from, to, limit);
        return List.copyOf(out.values());
    }
}
