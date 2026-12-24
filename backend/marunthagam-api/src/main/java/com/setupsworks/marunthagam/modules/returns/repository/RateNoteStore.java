package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Financial (rate-difference) credit and debit notes (ACC-15): a row of sales_credit_note or purchase_debit_note with rate_difference = true, its GST buckets in
 * rate_note_line, and the posted invoice it is raised against. Plain JDBC under RLS; every statement names the tenant.
 */
@Repository
public class RateNoteStore {

    public record Invoice(UUID id, String side, UUID branchId, String docNo, LocalDate docDate, UUID partyId, String partyName, String partyGstin, BigDecimal grandTotal, boolean inter) {
    }

    public record Bucket(BigDecimal gstRate, BigDecimal taxable, BigDecimal noted) {
    }

    public record Note(UUID id, String side, String docNo, LocalDate docDate, UUID branchId, UUID partyId, String partyName, UUID invoiceId, String invoiceNo, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal grand, String settleMode, String notes, String status, String cancelReason, Instant postedAt, long version) {
    }

    public record NewNote(UUID tenantId, String side, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID partyId, String partyName, String partyGstin, UUID invoiceId, String settleMode, String notes,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal grand, UUID key, UUID userId, Instant now) {
    }

    public record NewLine(BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    RateNoteStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    // ------------------------------------------------------------------ invoices

    private static final String SALE_INV = "select i.id, i.branch_id, i.doc_no, i.doc_date, i.party_id, coalesce(i.customer_name, p.name), i.customer_gstin, i.grand_total, "
            + "coalesce((select sum(l.igst) from sales_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id), 0) > 0 from sales_invoice i left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id "
            + "where i.tenant_id = :tenantId and i.status = 'POSTED' and i.branch_id in (:branches)";
    private static final String PURCHASE_INV = "select i.id, i.branch_id, i.doc_no, i.doc_date, i.party_id, p.name, p.gstin, i.grand_total, "
            + "coalesce((select sum(l.igst) from purchase_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id), 0) > 0 from purchase_invoice i join party p on p.id = i.party_id and p.tenant_id = i.tenant_id "
            + "where i.tenant_id = :tenantId and i.status = 'POSTED' and i.branch_id in (:branches)";

    private Invoice invoice(String side, java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Invoice(rs.getObject(1, UUID.class), side, rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getBigDecimal(8), rs.getBoolean(9));
    }

    public Optional<Invoice> invoice(UUID tenantId, String side, UUID id, Collection<UUID> branches) {
        return jdbc.query((sale(side) ? SALE_INV : PURCHASE_INV) + " and i.id = :id", t(tenantId).addValue("branches", branches).addValue("id", id), (rs, n) -> invoice(side, rs)).stream().findFirst();
    }

    public List<Invoice> invoices(UUID tenantId, String side, String like, Collection<UUID> branches, int limit) {
        MapSqlParameterSource p = t(tenantId).addValue("branches", branches).addValue("n", limit);
        String w = "";
        if (like != null) {
            w = " and (lower(i.doc_no) like :like escape '\\' or lower(coalesce(" + (sale(side) ? "i.customer_name, p.name" : "p.name") + ", '')) like :like escape '\\')";
            p.addValue("like", like);
        }
        return jdbc.query((sale(side) ? SALE_INV : PURCHASE_INV) + w + " order by i.doc_date desc, i.doc_no desc limit :n", p, (rs, n) -> invoice(side, rs));
    }

    /** The GST rates of the invoice with the taxable value at each and what live rate notes already took. */
    public List<Bucket> buckets(UUID tenantId, String side, UUID invoiceId) {
        String lines = sale(side) ? "sales_line" : "purchase_line";
        String noted = sale(side)
                ? "select l.gst_rate, sum(l.taxable) from rate_note_line l join sales_credit_note n on n.id = l.credit_note_id and n.tenant_id = l.tenant_id where l.tenant_id = :tenantId and n.sales_invoice_id = :id and n.status = 'POSTED' and n.rate_difference group by l.gst_rate"
                : "select l.gst_rate, sum(l.taxable) from rate_note_line l join purchase_debit_note n on n.id = l.debit_note_id and n.tenant_id = l.tenant_id where l.tenant_id = :tenantId and n.purchase_invoice_id = :id and n.status = 'POSTED' and n.rate_difference group by l.gst_rate";
        MapSqlParameterSource p = t(tenantId).addValue("id", invoiceId);
        java.util.Map<BigDecimal, BigDecimal> taken = new java.util.TreeMap<>();
        jdbc.query(noted, p, rs -> {
            taken.put(rs.getBigDecimal(1).stripTrailingZeros(), rs.getBigDecimal(2));
        });
        return jdbc.query("select gst_rate, sum(taxable) from " + lines + " where tenant_id = :tenantId and invoice_id = :id group by gst_rate order by gst_rate", p,
                (rs, n) -> new Bucket(rs.getBigDecimal(1), rs.getBigDecimal(2), taken.getOrDefault(rs.getBigDecimal(1).stripTrailingZeros(), BigDecimal.ZERO)));
    }

    private static boolean sale(String side) {
        return "SALE".equals(side);
    }

    // ------------------------------------------------------------------ notes

    private static final String SALE_NOTE = """
            select n.id, n.credit_note_no, n.note_date, n.branch_id, n.party_id, coalesce(n.customer_name, p.name), n.sales_invoice_id, i.doc_no, n.taxable_total, n.cgst_total, n.sgst_total, n.igst_total, n.grand_total,
                   n.settle_mode, n.notes, n.status, n.cancel_reason, n.posted_at, n.version
              from sales_credit_note n left join party p on p.id = n.party_id and p.tenant_id = n.tenant_id left join sales_invoice i on i.id = n.sales_invoice_id and i.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.rate_difference""";
    private static final String PURCHASE_NOTE = """
            select n.id, n.doc_no, n.doc_date, n.branch_id, n.party_id, p.name, n.purchase_invoice_id, i.doc_no, n.taxable_total, n.cgst_total, n.sgst_total, n.igst_total, n.grand_total,
                   null, n.notes, n.status, n.cancel_reason, n.posted_at, n.version
              from purchase_debit_note n join party p on p.id = n.party_id and p.tenant_id = n.tenant_id left join purchase_invoice i on i.id = n.purchase_invoice_id and i.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.rate_difference""";

    private static Note note(String side, java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp posted = rs.getTimestamp(18);
        return new Note(rs.getObject(1, UUID.class), side, rs.getString(2), rs.getDate(3).toLocalDate(), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8),
                rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getString(14), rs.getString(15), rs.getString(16), rs.getString(17), posted == null ? null : posted.toInstant(),
                rs.getLong(19));
    }

    private static String where(String status, String like, LocalDate from, LocalDate to, boolean sale, MapSqlParameterSource p) {
        String d = sale ? "n.note_date" : "n.doc_date";
        String no = sale ? "n.credit_note_no" : "n.doc_no";
        StringBuilder w = new StringBuilder();
        if (status != null) {
            w.append(" and n.status = :status");
            p.addValue("status", status);
        }
        if (like != null) {
            w.append(" and (lower(").append(no).append(") like :like escape '\\' or lower(coalesce(").append(sale ? "n.customer_name, p.name" : "p.name").append(", '')) like :like escape '\\' or lower(coalesce(i.doc_no, '')) like :like escape '\\')");
            p.addValue("like", like);
        }
        if (from != null) {
            w.append(" and ").append(d).append(" >= :from");
            p.addValue("from", Date.valueOf(from));
        }
        if (to != null) {
            w.append(" and ").append(d).append(" <= :to");
            p.addValue("to", Date.valueOf(to));
        }
        return w.toString();
    }

    /** Both kinds together, newest first. */
    public List<Note> notes(UUID tenantId, String side, String status, String like, LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource p = t(tenantId).addValue("o", offset).addValue("n", limit);
        String sql;
        if (side == null) {
            String s = SALE_NOTE + where(status, like, from, to, true, p);
            String u = PURCHASE_NOTE + where(status, like, from, to, false, p);
            sql = "select 'SALE' as side, x.* from (" + s + ") x union all select 'PURCHASE', y.* from (" + u + ") y order by 4 desc, 3 desc offset :o limit :n";
            sql = sql.replace("select 'SALE' as side, x.*", "select 'SALE' as side, x.*");
        } else if (sale(side)) {
            sql = "select 'SALE' as side, x.* from (" + SALE_NOTE + where(status, like, from, to, true, p) + ") x order by 4 desc, 3 desc offset :o limit :n";
        } else {
            sql = "select 'PURCHASE' as side, y.* from (" + PURCHASE_NOTE + where(status, like, from, to, false, p) + ") y order by 4 desc, 3 desc offset :o limit :n";
        }
        return jdbc.query(sql, p, (rs, n) -> {
            String sd = rs.getString(1);
            Timestamp posted = rs.getTimestamp(19);
            return new Note(rs.getObject(2, UUID.class), sd, rs.getString(3), rs.getDate(4).toLocalDate(), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class), rs.getString(7), rs.getObject(8, UUID.class), rs.getString(9),
                    rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getBigDecimal(14), rs.getString(15), rs.getString(16), rs.getString(17), rs.getString(18), posted == null ? null : posted.toInstant(),
                    rs.getLong(20));
        });
    }

    public long count(UUID tenantId, String side, String status, String like, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = t(tenantId);
        long total = 0;
        if (side == null || sale(side)) {
            Long n = jdbc.queryForObject("select count(*) from (" + SALE_NOTE + where(status, like, from, to, true, p) + ") x", p, Long.class);
            total += n == null ? 0 : n;
        }
        if (side == null || !sale(side)) {
            Long n = jdbc.queryForObject("select count(*) from (" + PURCHASE_NOTE + where(status, like, from, to, false, p) + ") y", p, Long.class);
            total += n == null ? 0 : n;
        }
        return total;
    }

    public Optional<Note> find(UUID tenantId, String side, UUID id, boolean forUpdate) {
        String base = sale(side) ? SALE_NOTE : PURCHASE_NOTE;
        return jdbc.query(base + " and n.id = :id" + (forUpdate ? " for update of n" : ""), t(tenantId).addValue("id", id), (rs, n) -> note(side, rs)).stream().findFirst();
    }

    public record Settle(String code, String label) {
    }

    /** The settlements of the platform list credit_note_settle_mode (never typed in code). */
    public List<Settle> settleOptions() {
        return jdbc.query("select code, label from lookup_option where list_code = 'credit_note_settle_mode' and active order by sort_order", (rs, n) -> new Settle(rs.getString(1), rs.getString(2)));
    }

    public Optional<UUID> byKey(UUID tenantId, String side, UUID key) {
        return jdbc.queryForList("select id from " + (sale(side) ? "sales_credit_note" : "purchase_debit_note") + " where tenant_id = :tenantId and idempotency_key = :k", t(tenantId).addValue("k", key), UUID.class).stream().findFirst();
    }

    public UUID insert(NewNote n, List<NewLine> lines) {
        UUID id = Uuids.v7();
        MapSqlParameterSource p = t(n.tenantId()).addValue("id", id).addValue("branch", n.branchId()).addValue("fy", n.fyId()).addValue("no", n.docNo()).addValue("date", Date.valueOf(n.docDate())).addValue("party", n.partyId())
                .addValue("name", n.partyName()).addValue("gstin", n.partyGstin()).addValue("inv", n.invoiceId()).addValue("settle", n.settleMode()).addValue("notes", n.notes()).addValue("tx", n.taxable()).addValue("c", n.cgst())
                .addValue("s", n.sgst()).addValue("i", n.igst()).addValue("g", n.grand()).addValue("key", n.key(), java.sql.Types.OTHER).addValue("u", n.userId()).addValue("now", Timestamp.from(n.now()));
        if (sale(n.side())) {
            jdbc.update("""
                    insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id, customer_name, customer_gstin, sales_invoice_id, settle_mode, notes, status, taxable_total, cgst_total, sgst_total,
                        igst_total, grand_total, idempotency_key, posted_at, rate_difference, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :branch, :fy, :no, :date, :party, :name, :gstin, :inv, :settle, :notes, 'POSTED', :tx, :c, :s, :i, :g, :key, :now, true, :now, :u, :now, :u)""", p);
        } else {
            jdbc.update("""
                    insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, purchase_invoice_id, notes, status, taxable_total, cgst_total, sgst_total, igst_total, grand_total, idempotency_key,
                        posted_at, rate_difference, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :branch, :fy, :no, :date, :party, :inv, :notes, 'POSTED', :tx, :c, :s, :i, :g, :key, :now, true, :now, :u, :now, :u)""", p);
        }
        int no = 1;
        for (NewLine l : lines) {
            jdbc.update("insert into rate_note_line (id, tenant_id, " + (sale(n.side()) ? "credit_note_id" : "debit_note_id") + ", line_no, gst_rate, taxable, cgst, sgst, igst, created_at, created_by) values (:lid, :tenantId, :id, :no, :r, :t, :c, :s, :i, :now, :u)",
                    new MapSqlParameterSource("lid", Uuids.v7()).addValue("tenantId", n.tenantId()).addValue("id", id).addValue("no", no++).addValue("r", l.gstRate()).addValue("t", l.taxable()).addValue("c", l.cgst()).addValue("s", l.sgst())
                            .addValue("i", l.igst()).addValue("now", Timestamp.from(n.now())).addValue("u", n.userId()));
        }
        return id;
    }

    public void cancel(UUID tenantId, String side, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("update " + (sale(side) ? "sales_credit_note" : "purchase_debit_note") + " set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :r, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id",
                t(tenantId).addValue("id", id).addValue("r", reason).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    public List<NewLine> lines(UUID tenantId, String side, UUID noteId) {
        return jdbc.query("select gst_rate, taxable, cgst, sgst, igst from rate_note_line where tenant_id = :tenantId and " + (sale(side) ? "credit_note_id" : "debit_note_id") + " = :id order by line_no", t(tenantId).addValue("id", noteId),
                (rs, n) -> new NewLine(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
    }

    /** Whether the purchase these goods came on took its GST as input tax credit; true when it can't be traced. */
    public boolean purchaseInputCredit(UUID tenantId, UUID purchaseInvoiceId) {
        return jdbc.query("select input_credit from purchase_invoice where tenant_id = :tenantId and id = :id",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("tenantId", tenantId).addValue("id", purchaseInvoiceId),
                rs -> !rs.next() || rs.getBoolean(1));
    }

    /** The same, for the goods going back on a purchase return. */
    public boolean returnInputCredit(UUID tenantId, UUID purchaseReturnId) {
        return jdbc.query("""
                select o.input_credit from purchase_return r
                  join purchase_invoice o on o.id = r.invoice_id and o.tenant_id = r.tenant_id
                 where r.tenant_id = :tenantId and r.id = :id""",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("tenantId", tenantId).addValue("id", purchaseReturnId),
                rs -> !rs.next() || rs.getBoolean(1));
    }
}
