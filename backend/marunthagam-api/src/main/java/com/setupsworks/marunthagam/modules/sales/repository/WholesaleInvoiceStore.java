package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The wholesale invoice page's own data (WHS-06, WHS-15, WHS-16, DOC-06): dispatch, charges, linked credit notes, e-invoice facts. Every statement names the tenant. */
@Repository
public class WholesaleInvoiceStore {

    public record Dispatch(String orderNo, LocalDate orderDate, String lrNo, LocalDate lrDate, UUID transporterId, String transporterName, String vehicleNo, Integer cases, BigDecimal weightKg, long version) {
    }

    public record Charge(String kind, BigDecimal amount, BigDecimal gstRate, BigDecimal gstAmount) {
    }

    public record CreditNote(UUID id, String docNo, LocalDate date, String reasonCode, BigDecimal taxable, BigDecimal tax, BigDecimal total) {
    }

    /** What the invoice's header holds about its e-invoice, and who the parties are (for the e-invoice payload). */
    public record Facts(String status, String saleType, UUID branchId, LocalDate docDate, String docNo, String irn, String ackNo, Instant ackAt, String signedQr, String provider, BigDecimal chargesTotal,
            BigDecimal chargesGst, BigDecimal roundOff, BigDecimal grandTotal, String sellerGstin, String sellerName, String sellerAddress, String sellerCity, String sellerPin, String sellerState,
            String buyerGstin, String buyerName, String buyerAddress, String buyerCity, String buyerPin, String buyerState, String financialYear, boolean billOfSupply,
            Instant cancelledAt, String cancelCode, String cancelRemark, boolean liveEwayBill) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    WholesaleInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId, UUID invoiceId) {
        return new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId);
    }

    public Optional<Dispatch> dispatch(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select * from sales_invoice_dispatch where tenant_id = :t and invoice_id = :i", t(tenantId, invoiceId), (rs, n) -> {
            Date od = rs.getDate("order_date");
            Date ld = rs.getDate("lr_date");
            return new Dispatch(rs.getString("order_no"), od == null ? null : od.toLocalDate(), rs.getString("lr_no"), ld == null ? null : ld.toLocalDate(), rs.getObject("transporter_id", UUID.class),
                    rs.getString("transporter_name"), rs.getString("vehicle_no"), (Integer) rs.getObject("cases"), rs.getBigDecimal("weight_kg"), rs.getLong("version"));
        }).stream().findFirst();
    }

    public void saveDispatch(UUID tenantId, UUID invoiceId, Dispatch d, UUID userId, Instant now) {
        jdbc.update("insert into sales_invoice_dispatch (invoice_id, tenant_id, order_no, order_date, lr_no, lr_date, transporter_id, transporter_name, vehicle_no, cases, weight_kg, updated_at, updated_by) "
                + "values (:i, :t, :on, :od, :lr, :ld, :tid, :tn, :v, :c, :w, :now, :u) on conflict (invoice_id) do update set order_no = :on, order_date = :od, lr_no = :lr, lr_date = :ld, transporter_id = :tid, "
                + "transporter_name = :tn, vehicle_no = :v, cases = :c, weight_kg = :w, updated_at = :now, updated_by = :u, version = sales_invoice_dispatch.version + 1",
                t(tenantId, invoiceId).addValue("on", d.orderNo()).addValue("od", d.orderDate() == null ? null : Date.valueOf(d.orderDate()), Types.DATE).addValue("lr", d.lrNo())
                        .addValue("ld", d.lrDate() == null ? null : Date.valueOf(d.lrDate()), Types.DATE).addValue("tid", d.transporterId(), Types.OTHER).addValue("tn", d.transporterName()).addValue("v", d.vehicleNo())
                        .addValue("c", d.cases(), Types.INTEGER).addValue("w", d.weightKg(), Types.NUMERIC).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
    }

    public List<Charge> charges(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select kind, amount, gst_rate, gst_amount from sales_invoice_charge where tenant_id = :t and invoice_id = :i order by kind", t(tenantId, invoiceId),
                (rs, n) -> new Charge(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)));
    }

    /** The POSTED credit notes made against this invoice, with the reason of the return they came from. */
    public List<CreditNote> creditNotes(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select cn.id, cn.credit_note_no, cn.note_date, sr.reason_code, cn.taxable_total, cn.cgst_total + cn.sgst_total + cn.igst_total + cn.cess_total as tax, cn.grand_total "
                + "from sales_credit_note cn left join sales_return sr on sr.id = cn.sales_return_id and sr.tenant_id = cn.tenant_id where cn.tenant_id = :t and cn.sales_invoice_id = :i and cn.status = 'POSTED' order by cn.note_date, cn.credit_note_no",
                t(tenantId, invoiceId), (rs, n) -> new CreditNote(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7)));
    }

    public Set<Integer> replacementLines(UUID tenantId, UUID invoiceId) {
        return new TreeSet<>(jdbc.queryForList("select line_no from sales_line where tenant_id = :t and invoice_id = :i and replacement", t(tenantId, invoiceId), Integer.class));
    }

    public Optional<Facts> facts(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select i.status, i.sale_type, i.branch_id, i.doc_date, i.doc_no, i.einvoice_irn, i.einvoice_ack_no, i.einvoice_ack_at, i.einvoice_signed_qr, i.einvoice_provider, i.einvoice_cancelled_at, i.einvoice_cancel_code, i.einvoice_cancel_remark, "
                + "exists (select 1 from eway_bill e where e.tenant_id = i.tenant_id and e.invoice_id = i.id and e.status = 'GENERATED') as live_eway, i.charges_total, i.charges_gst_total, "
                + "i.round_off, i.grand_total, i.bill_of_supply, c.gstin as s_gstin, c.legal_name as s_name, c.address_line1 as s_addr, c.city as s_city, c.pin as s_pin, c.state_code as s_state, "
                + "coalesce(i.customer_gstin, p.gstin) as b_gstin, coalesce(i.customer_name, p.name) as b_name, pa.line1 as b_addr, pa.city as b_city, pa.pincode as b_pin, coalesce(pa.state_code, p.state_code) as b_state, "
                + "(select to_char(f.start_date, 'YY') || '-' || to_char(f.end_date, 'YY') from financial_year f where f.id = i.fy_id and f.tenant_id = i.tenant_id) as fy "
                + "from sales_invoice i join company c on c.id = i.company_id and c.tenant_id = i.tenant_id left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id "
                + "left join lateral (select a.line1, a.city, a.pincode, a.state_code from party_address a where a.party_id = i.party_id and a.tenant_id = i.tenant_id order by a.created_at limit 1) pa on true "
                + "where i.tenant_id = :t and i.id = :i", t(tenantId, invoiceId), (rs, n) -> {
                    Timestamp ack = rs.getTimestamp("einvoice_ack_at");
                    return new Facts(rs.getString("status"), rs.getString("sale_type"), rs.getObject("branch_id", UUID.class), rs.getDate("doc_date").toLocalDate(), rs.getString("doc_no"), rs.getString("einvoice_irn"),
                            rs.getString("einvoice_ack_no"), ack == null ? null : ack.toInstant(), rs.getString("einvoice_signed_qr"), rs.getString("einvoice_provider"), rs.getBigDecimal("charges_total"), rs.getBigDecimal("charges_gst_total"),
                            rs.getBigDecimal("round_off"), rs.getBigDecimal("grand_total"), rs.getString("s_gstin"), rs.getString("s_name"), rs.getString("s_addr"), rs.getString("s_city"), rs.getString("s_pin"), rs.getString("s_state"),
                            rs.getString("b_gstin"), rs.getString("b_name"), rs.getString("b_addr"), rs.getString("b_city"), rs.getString("b_pin"), rs.getString("b_state"), rs.getString("fy"), rs.getBoolean("bill_of_supply"),
                            instant(rs.getTimestamp("einvoice_cancelled_at")), rs.getString("einvoice_cancel_code"), rs.getString("einvoice_cancel_remark"), rs.getBoolean("live_eway"));
                }).stream().findFirst();
    }

    public record EInvoiceRow(UUID id, String docNo, LocalDate docDate, String customerName, String buyerGstin, BigDecimal grandTotal, String irn, Instant ackAt, String provider, boolean cancelled) {
    }

    private static final String EI_FROM = " from sales_invoice i left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id where i.tenant_id = :t and i.status = 'POSTED' and i.sale_type = 'WHOLESALE'";

    private static String eiWhere(String status, String like, java.time.LocalDate from, java.time.LocalDate to, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if ("MADE".equals(status)) {
            w.append(" and i.einvoice_irn is not null and i.einvoice_cancelled_at is null");
        } else if ("CANCELLED".equals(status)) {
            w.append(" and i.einvoice_cancelled_at is not null");
        } else if ("PENDING".equals(status)) {
            w.append(" and i.einvoice_irn is null and not i.bill_of_supply and coalesce(i.customer_gstin, p.gstin) is not null");
        } else if ("NOT_REGISTERED".equals(status)) {
            w.append(" and i.einvoice_irn is null and coalesce(i.customer_gstin, p.gstin) is null");
        }
        if (like != null) {
            w.append(" and (lower(i.doc_no) like :like escape '\\' or lower(coalesce(i.customer_name, p.name, '')) like :like escape '\\')");
            p.addValue("like", like);
        }
        if (from != null) {
            w.append(" and i.doc_date >= :from");
            p.addValue("from", Date.valueOf(from));
        }
        if (to != null) {
            w.append(" and i.doc_date <= :to");
            p.addValue("to", Date.valueOf(to));
        }
        return w.toString();
    }

    public long countEInvoices(UUID tenantId, String status, String like, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*)" + EI_FROM + eiWhere(status, like, from, to, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** Posted wholesale invoices, oldest unmade first for the pending view (so the earliest get an IRN first), else newest first. */
    public List<EInvoiceRow> eInvoices(UUID tenantId, String status, String like, LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("o", offset).addValue("n", limit);
        String w = eiWhere(status, like, from, to, p);
        return jdbc.query("select i.id, i.doc_no, i.doc_date, coalesce(i.customer_name, p.name) as cn, coalesce(i.customer_gstin, p.gstin) as g, i.grand_total, i.einvoice_irn, i.einvoice_ack_at, i.einvoice_provider, i.einvoice_cancelled_at is not null" + EI_FROM + w
                + " order by " + ("PENDING".equals(status) ? "i.doc_date, i.doc_no" : "i.doc_date desc, i.doc_no desc") + " offset :o limit :n", p, (rs, n) -> {
                    Timestamp ack = rs.getTimestamp(8);
                    return new EInvoiceRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getString(7), ack == null ? null : ack.toInstant(), rs.getString(9), rs.getBoolean(10));
                });
    }

    public long[] eInvoiceCounts(UUID tenantId) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        return new long[] { countEInvoices(tenantId, "PENDING", null, null, null), countEInvoices(tenantId, "MADE", null, null, null), countEInvoices(tenantId, "NOT_REGISTERED", null, null, null), countEInvoices(tenantId, "CANCELLED", null, null, null) };
    }

    public List<String> itemHsn(UUID tenantId, UUID invoiceId) {
        return jdbc.queryForList("select coalesce(it.hsn_code, '') from sales_line l join item it on it.id = l.item_id and it.tenant_id = l.tenant_id where l.tenant_id = :t and l.invoice_id = :i order by l.line_no", t(tenantId, invoiceId), String.class);
    }

    /** Stores the e-invoice facts once (never over an existing IRN); false when the invoice already has one. */
    public boolean saveEinvoice(UUID tenantId, UUID invoiceId, String irn, String ackNo, Instant ackAt, String signedQr, String provider, UUID userId, Instant now) {
        return jdbc.update("update sales_invoice set einvoice_irn = :irn, einvoice_ack_no = :ack, einvoice_ack_at = :at, einvoice_signed_qr = :qr, einvoice_provider = :p, updated_at = :now, updated_by = :u "
                + "where tenant_id = :t and id = :i and einvoice_irn is null", t(tenantId, invoiceId).addValue("irn", irn).addValue("ack", ackNo).addValue("at", Timestamp.from(ackAt)).addValue("qr", signedQr).addValue("p", provider)
                .addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER)) == 1;
    }

    /** Marks the IRN cancelled once; false when it changed or was cancelled meanwhile. The IRN itself stays. */
    public boolean cancelEinvoice(UUID tenantId, UUID invoiceId, String irn, Instant at, String code, String remark, UUID userId, Instant now) {
        return jdbc.update("update sales_invoice set einvoice_cancelled_at = :at, einvoice_cancel_code = :c, einvoice_cancel_remark = :r, einvoice_cancelled_by = :u, updated_at = :now, updated_by = :u "
                + "where tenant_id = :t and id = :i and einvoice_irn = :irn and einvoice_cancelled_at is null", t(tenantId, invoiceId).addValue("irn", irn).addValue("at", Timestamp.from(at)).addValue("c", code)
                .addValue("r", remark).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER)) == 1;
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
