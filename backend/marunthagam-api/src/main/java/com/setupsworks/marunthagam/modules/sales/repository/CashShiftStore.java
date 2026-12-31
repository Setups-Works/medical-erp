package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Counter shifts (POS-14). Every statement names the tenant. Live figures read the posted bills of the branch inside the shift's window. */
@Repository
public class CashShiftStore {

    public record Header(UUID id, UUID branchId, String branchName, String status, Instant openedAt, UUID openedBy, BigDecimal openingFloat, Instant closedAt, UUID closedBy, Integer billsCount,
            BigDecimal salesTotal, BigDecimal expectedCash, BigDecimal countedCash, BigDecimal variance, String closeNote, UUID idempotencyKey, long version, BigDecimal cashRefunds, BigDecimal voucherCash) {
    }

    /** Bills posted in a window: how many, their total and per tender what came in (CASH = bill total less what was paid another way). */
    public record Live(int bills, BigDecimal salesTotal, Map<String, BigDecimal> tenders, BigDecimal refunds, BigDecimal voucherCash) {

        /** What the drawer should hold above the float. */
        public BigDecimal cash() {
            return tenders.get("CASH").add(voucherCash).subtract(refunds);
        }
    }

    public record Count(int denomination, int notes, BigDecimal amount) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    CashShiftStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String SELECT = "select s.*, b.name as branch_name from cash_shift s join branch b on b.id = s.branch_id and b.tenant_id = s.tenant_id ";

    private static Header header(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp closed = rs.getTimestamp("closed_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("status"), rs.getTimestamp("opened_at").toInstant(),
                rs.getObject("opened_by", UUID.class), rs.getBigDecimal("opening_float"), closed == null ? null : closed.toInstant(), rs.getObject("closed_by", UUID.class),
                (Integer) rs.getObject("bills_count"), rs.getBigDecimal("sales_total"), rs.getBigDecimal("expected_cash"), rs.getBigDecimal("counted_cash"), rs.getBigDecimal("variance"),
                rs.getString("close_note"), rs.getObject("idempotency_key", UUID.class), rs.getLong("version"), rs.getBigDecimal("cash_refunds"), rs.getBigDecimal("voucher_cash"));
    }

    public long count(UUID tenantId, Collection<UUID> branches, String status) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches);
        if (status != null) {
            p.addValue("status", status);
        }
        Long n = jdbc.queryForObject("select count(*) from cash_shift s where s.tenant_id = :t and s.branch_id in (:branches)" + (status == null ? "" : " and s.status = :status"), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Collection<UUID> branches, String status, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches).addValue("offset", offset).addValue("limit", limit);
        if (status != null) {
            p.addValue("status", status);
        }
        return jdbc.query(SELECT + "where s.tenant_id = :t and s.branch_id in (:branches)" + (status == null ? "" : " and s.status = :status") + " order by s.opened_at desc, s.id offset :offset limit :limit", p, (rs, n) -> header(rs));
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + "where s.tenant_id = :t and s.id = :id" + (forUpdate ? " for update of s" : ""), new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> header(rs)).stream().findFirst();
    }

    public Optional<Header> findOpen(UUID tenantId, UUID branchId) {
        return jdbc.query(SELECT + "where s.tenant_id = :t and s.branch_id = :b and s.status = 'OPEN'", new MapSqlParameterSource("t", tenantId).addValue("b", branchId), (rs, n) -> header(rs)).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + "where s.tenant_id = :t and s.idempotency_key = :k", new MapSqlParameterSource("t", tenantId).addValue("k", key), (rs, n) -> header(rs)).stream().findFirst();
    }

    public UUID insert(UUID tenantId, UUID branchId, UUID userId, BigDecimal openingFloat, UUID key, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("insert into cash_shift (id, tenant_id, branch_id, opened_at, opened_by, opening_float, idempotency_key, created_at, created_by, updated_at, updated_by) "
                + "values (:id, :t, :b, :now, :u, :f, :k, :now, :u, :now, :u)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("b", branchId).addValue("now", Timestamp.from(now)).addValue("u", userId).addValue("f", openingFloat).addValue("k", key, Types.OTHER));
        return id;
    }

    /** The bills posted at the branch from {@code from} to {@code to} (null = now). A bill's cash is its total less what was paid by UPI, card, wallet or credit. */
    public Live live(UUID tenantId, UUID branchId, Instant from, Instant to) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("b", branchId).addValue("from", Timestamp.from(from)).addValue("to", to == null ? null : Timestamp.from(to), Types.TIMESTAMP);
        String window = "si.tenant_id = :t and si.branch_id = :b and si.status = 'POSTED' and si.posted_at >= :from and (cast(:to as timestamptz) is null or si.posted_at <= :to)";
        Map<String, Object> total = jdbc.queryForMap("select count(*) as n, coalesce(sum(si.grand_total), 0) as total, coalesce(sum(si.grand_total - coalesce((select sum(sp.amount) from sales_payment sp "
                + "where sp.invoice_id = si.id and sp.tenant_id = si.tenant_id and sp.tender <> 'CASH'), 0)), 0) as cash from sales_invoice si where " + window, p);
        Map<String, BigDecimal> tenders = new LinkedHashMap<>();
        tenders.put("CASH", (BigDecimal) total.get("cash"));
        jdbc.query("select sp.tender, sum(sp.amount) from sales_payment sp join sales_invoice si on si.id = sp.invoice_id and si.tenant_id = sp.tenant_id where sp.tender <> 'CASH' and " + window + " group by sp.tender order by sp.tender", p,
                rs -> {
                    tenders.put(rs.getString(1), rs.getBigDecimal(2));
                });
        // Cash refunds: posted credit notes of the branch settled as REFUND in the window (a credit note has no time of day other than when it was posted).
        BigDecimal refunds = jdbc.queryForObject("select coalesce(sum(cn.grand_total), 0) from sales_credit_note cn where cn.tenant_id = :t and cn.branch_id = :b and cn.status = 'POSTED' and cn.settle_mode = 'REFUND' "
                + "and cn.posted_at >= :from and (cast(:to as timestamptz) is null or cn.posted_at <= :to)", p, BigDecimal.class);
        // A return whose money went back online in the same window never left the drawer (POS-08).
        BigDecimal online = jdbc.queryForObject("select coalesce(sum(f.amount), 0) from payment_gateway_refund f join sales_credit_note cn on cn.id = f.credit_note_id and cn.tenant_id = f.tenant_id "
                + "where f.tenant_id = :t and f.status <> 'FAILED' and cn.branch_id = :b and cn.status = 'POSTED' and cn.settle_mode = 'REFUND' and cn.posted_at >= :from and f.created_at >= :from "
                + "and (cast(:to as timestamptz) is null or (cn.posted_at <= :to and f.created_at <= :to))", p, BigDecimal.class);
        refunds = refunds.subtract(online);
        // Gift vouchers sold for cash, less those refunded in cash (CRM-09).
        BigDecimal vouchers = jdbc.queryForObject("select coalesce(sum(case kind when 'SALE' then amount else -amount end), 0) from gift_voucher_entry e where e.tenant_id = :t and e.branch_id = :b and e.tender = 'CASH' "
                + "and e.created_at >= :from and (cast(:to as timestamptz) is null or e.created_at <= :to)", p, BigDecimal.class);
        return new Live(((Number) total.get("n")).intValue(), (BigDecimal) total.get("total"), tenders, refunds == null ? BigDecimal.ZERO : refunds, vouchers == null ? BigDecimal.ZERO : vouchers);
    }

    public record Transaction(UUID id, String docNo, Instant postedAt, String customerName, BigDecimal total, BigDecimal cash, String paymentLabel) {
    }

    private static final String WINDOW = "si.tenant_id = :t and si.branch_id = :b and si.status = 'POSTED' and si.posted_at >= :from and (cast(:to as timestamptz) is null or si.posted_at <= :to)";

    private static MapSqlParameterSource window(UUID tenantId, UUID branchId, Instant from, Instant to) {
        return new MapSqlParameterSource("t", tenantId).addValue("b", branchId).addValue("from", Timestamp.from(from)).addValue("to", to == null ? null : Timestamp.from(to), Types.TIMESTAMP);
    }

    /** What each card machine took in the window; card payments with no machine chosen come under a null name. */
    public List<Map.Entry<String, BigDecimal>> cardMachines(UUID tenantId, UUID branchId, Instant from, Instant to) {
        return jdbc.query("select ct.name, sum(sp.amount) from sales_payment sp join sales_invoice si on si.id = sp.invoice_id and si.tenant_id = sp.tenant_id "
                + "left join card_terminal ct on ct.id = sp.terminal_id and ct.tenant_id = sp.tenant_id where sp.tender = 'CARD' and " + WINDOW + " group by ct.id, ct.name order by lower(ct.name) nulls last",
                window(tenantId, branchId, from, to), (rs, n) -> new java.util.AbstractMap.SimpleEntry<>(rs.getString(1), rs.getBigDecimal(2)));
    }

    public long transactionCount(UUID tenantId, UUID branchId, Instant from, Instant to) {
        Long n = jdbc.queryForObject("select count(*) from sales_invoice si where " + WINDOW, window(tenantId, branchId, from, to), Long.class);
        return n == null ? 0 : n;
    }

    /** The bills posted in the window, newest first, with the cash each kept (total less the non-cash payments). */
    public List<Transaction> transactions(UUID tenantId, UUID branchId, Instant from, Instant to, int offset, int limit) {
        return jdbc.query("select si.id, si.doc_no, si.posted_at, si.customer_name, si.grand_total, si.grand_total - coalesce((select sum(sp.amount) from sales_payment sp where sp.invoice_id = si.id and sp.tenant_id = si.tenant_id and sp.tender <> 'CASH'), 0) as cash, "
                + "si.payment_mode_label from sales_invoice si where " + WINDOW + " order by si.posted_at desc, si.id offset :offset limit :limit", window(tenantId, branchId, from, to).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Transaction(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7)));
    }

    public void close(UUID tenantId, UUID id, UUID userId, Instant now, Live live, BigDecimal expected, BigDecimal counted, String note, List<Count> counts) {
        jdbc.update("update cash_shift set status = 'CLOSED', closed_at = :now, closed_by = :u, bills_count = :n, sales_total = :sales, cash_refunds = :ref, voucher_cash = :voucher, expected_cash = :exp, counted_cash = :cnt, variance = :var, close_note = :note, "
                + "updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("now", Timestamp.from(now)).addValue("u", userId).addValue("n", live.bills()).addValue("sales", live.salesTotal()).addValue("ref", live.refunds()).addValue("voucher", live.voucherCash())
                        .addValue("exp", expected).addValue("cnt", counted).addValue("var", counted.subtract(expected)).addValue("note", note));
        for (Count c : counts) {
            jdbc.update("insert into cash_shift_count (id, tenant_id, shift_id, denomination, notes_count, amount) values (:i, :t, :s, :d, :n, :a)",
                    new MapSqlParameterSource("i", Uuids.v7()).addValue("t", tenantId).addValue("s", id).addValue("d", c.denomination()).addValue("n", c.notes()).addValue("a", c.amount()));
        }
        live.tenders().forEach((tender, amount) -> jdbc.update("insert into cash_shift_tender (id, tenant_id, shift_id, tender, amount) values (:i, :t, :s, :d, :a)",
                new MapSqlParameterSource("i", Uuids.v7()).addValue("t", tenantId).addValue("s", id).addValue("d", tender).addValue("a", amount)));
    }

    public List<Count> counts(UUID tenantId, UUID shiftId) {
        return jdbc.query("select denomination, notes_count, amount from cash_shift_count where tenant_id = :t and shift_id = :s order by denomination desc", new MapSqlParameterSource("t", tenantId).addValue("s", shiftId),
                (rs, n) -> new Count(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3)));
    }

    public Map<String, BigDecimal> tenders(UUID tenantId, UUID shiftId) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        jdbc.query("select tender, amount from cash_shift_tender where tenant_id = :t and shift_id = :s order by tender", new MapSqlParameterSource("t", tenantId).addValue("s", shiftId), rs -> {
            out.put(rs.getString(1), rs.getBigDecimal(2));
        });
        return out;
    }
}
