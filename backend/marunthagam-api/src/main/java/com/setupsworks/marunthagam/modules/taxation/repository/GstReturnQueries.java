package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Tax lines of posted documents for one company and period. Notes and returns carry positive amounts. */
@Repository
public class GstReturnQueries {

    /** One tax line of an outward document. {@code note} marks a credit note or return. */
    public record Outward(boolean note, UUID docId, String docNo, LocalDate date, String gstin, String pos,
            BigDecimal docTotal, BigDecimal originalTotal, BigDecimal cess, String hsn, BigDecimal qty, BigDecimal rate,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    /** One tax line of an inward document; {@code invoiceId} is the purchase the credit belongs to. */
    public record Inward(boolean note, UUID invoiceId, String invoiceNo, LocalDate date, String gstin, String supplier,
            BigDecimal cess, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, boolean inputCredit, BigDecimal rate) {
    }

    public record Series(String from, String to, long total, long cancelled) {
    }

    private final JdbcTemplate jdbc;

    public GstReturnQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String OUTWARD = """
            with scope as (select ?::uuid as tenant, ?::uuid as company, ?::date as d1, ?::date as d2)
            select false as note, s.id as doc_id, s.doc_no, s.doc_date, s.customer_gstin as gstin,
                   s.place_of_supply as pos, s.grand_total as doc_total, s.grand_total as original_total,
                   s.cess_total as cess, l.hsn, l.qty, l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst
              from scope c
              join sales_invoice s on s.tenant_id = c.tenant and s.company_id = c.company and s.status = 'POSTED'
                   and s.doc_date between c.d1 and c.d2
              join (select sl.tenant_id, sl.invoice_id, coalesce(sl.hsn_code, i.hsn_code) as hsn, sl.qty, sl.gst_rate, sl.taxable,
                           sl.cgst, sl.sgst, sl.igst
                      from sales_line sl left join item i on i.id = sl.item_id and i.tenant_id = sl.tenant_id
                    union all
                    select tenant_id, invoice_id, sac_code, qty, gst_rate, taxable, cgst, sgst, igst
                      from sales_service_line
                    union all
                    -- Freight, packing... taxed on the invoice (DOC-06): part of the supply, so under the HSN whose rate they took.
                    select x.tenant_id, x.invoice_id,
                           (select coalesce(sl.hsn_code, i.hsn_code) from sales_line sl
                              left join item i on i.id = sl.item_id and i.tenant_id = sl.tenant_id
                             where sl.tenant_id = x.tenant_id and sl.invoice_id = x.invoice_id
                             order by sl.gst_rate desc, sl.line_no limit 1),
                           0, x.gst_rate, x.amount,
                           case when h.igst_total = 0 then x.gst_amount / 2 else 0 end,
                           case when h.igst_total = 0 then x.gst_amount / 2 else 0 end,
                           case when h.igst_total = 0 then 0 else x.gst_amount end
                      from sales_invoice_charge x
                      join sales_invoice h on h.id = x.invoice_id and h.tenant_id = x.tenant_id
                     where x.gst_rate > 0) l on l.invoice_id = s.id and l.tenant_id = s.tenant_id
            union all
            select true, n.id, n.credit_note_no, n.note_date, n.customer_gstin, o.place_of_supply, n.grand_total,
                   o.grand_total, n.cess_total, l.hsn, l.qty, l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst
              from scope c
              -- A note for goods taken back without their bill corrects no invoice, so it is no GST credit note (rule 53(1A)).
              join sales_credit_note n on n.tenant_id = c.tenant and n.status = 'POSTED'
                   and n.note_date between c.d1 and c.d2
                   and not exists (select 1 from sales_return w where w.tenant_id = n.tenant_id and w.id = n.sales_return_id
                                   and w.no_bill)
              join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id and b.company_id = c.company
              left join sales_invoice o on o.id = n.sales_invoice_id and o.tenant_id = n.tenant_id
              join lateral (
                    select sl.hsn_code as hsn, r.qty, r.gst_rate, r.taxable, r.cgst, r.sgst, r.igst
                      from sales_return_line r
                      left join sales_line sl on sl.id = r.sales_line_id and sl.tenant_id = r.tenant_id
                     where r.tenant_id = n.tenant_id and r.return_id = n.sales_return_id
                    union all
                    select null, 0, x.gst_rate, x.taxable, x.cgst, x.sgst, x.igst
                      from rate_note_line x where x.tenant_id = n.tenant_id and x.credit_note_id = n.id
                    union all
                    select null, 0,
                           round((n.cgst_total + n.sgst_total + n.igst_total) * 100 / nullif(n.taxable_total, 0), 2),
                           n.taxable_total, n.cgst_total, n.sgst_total, n.igst_total
                     where n.sales_return_id is null and not exists (select 1 from rate_note_line x
                           where x.tenant_id = n.tenant_id and x.credit_note_id = n.id)) l on true
            union all
            select true, r.id, r.return_no, r.return_date, o.customer_gstin, o.place_of_supply, r.grand_total,
                   o.grand_total, r.cess_total, sl.hsn_code, x.qty, x.gst_rate, x.taxable, x.cgst, x.sgst, x.igst
              from scope c
              join sales_return r on r.tenant_id = c.tenant and r.status = 'POSTED'
                   and r.return_date between c.d1 and c.d2
              join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id and b.company_id = c.company
              join sales_return_line x on x.return_id = r.id and x.tenant_id = r.tenant_id
              left join sales_line sl on sl.id = x.sales_line_id and sl.tenant_id = x.tenant_id
              left join sales_invoice o on o.id = r.sales_invoice_id and o.tenant_id = r.tenant_id
             where not exists (select 1 from sales_credit_note n where n.tenant_id = r.tenant_id
                   and n.sales_return_id = r.id and n.status = 'POSTED')
            union all
            -- Goods sent to another GSTIN of the business: a supply to a registered person.
            select false, t.id, t.doc_no, t.doc_date, t.to_gstin, t.place_of_supply, t.grand_total, t.grand_total, 0, l.hsn, l.qty,
                   l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst
              from scope c
              join transfer_invoice t on t.tenant_id = c.tenant and t.from_company_id = c.company and t.status = 'POSTED'
                   and t.doc_date between c.d1 and c.d2
              join transfer_invoice_line l on l.invoice_id = t.id and l.tenant_id = t.tenant_id
            order by 4, 3""";

    private static final String INWARD = """
            with scope as (select ?::uuid as tenant, ?::uuid as company, ?::date as d1, ?::date as d2)
            select false as note, p.id as invoice_id, p.supplier_invoice_no as invoice_no,
                   coalesce(p.supplier_invoice_date, p.doc_date) as date, s.gstin, s.name, p.cess_total as cess,
                   l.taxable, l.cgst, l.sgst, l.igst, p.input_credit, l.gst_rate
              from scope c
              join purchase_invoice p on p.tenant_id = c.tenant and p.status = 'POSTED'
                   and p.doc_date between c.d1 and c.d2
              join branch b on b.id = p.branch_id and b.tenant_id = p.tenant_id and b.company_id = c.company
              join party s on s.id = p.party_id and s.tenant_id = p.tenant_id
              join purchase_line l on l.invoice_id = p.id and l.tenant_id = p.tenant_id
            union all
            select true, r.invoice_id, r.doc_no, r.doc_date, s.gstin, s.name, r.cess_total, l.taxable, l.cgst, l.sgst,
                   l.igst, o.input_credit, l.gst_rate
              from scope c
              join purchase_return r on r.tenant_id = c.tenant and r.status = 'POSTED'
                   and r.doc_date between c.d1 and c.d2
              join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id and b.company_id = c.company
              join party s on s.id = r.party_id and s.tenant_id = r.tenant_id
              join purchase_return_line l on l.return_id = r.id and l.tenant_id = r.tenant_id
              left join purchase_invoice o on o.id = r.invoice_id and o.tenant_id = r.tenant_id
            union all
            select true, n.purchase_invoice_id, n.doc_no, n.doc_date, s.gstin, s.name, n.cess_total, x.taxable, x.cgst,
                   x.sgst, x.igst, o.input_credit, x.gst_rate
              from scope c
              join purchase_debit_note n on n.tenant_id = c.tenant and n.status = 'POSTED' and n.rate_difference
                   and n.doc_date between c.d1 and c.d2
              join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id and b.company_id = c.company
              join party s on s.id = n.party_id and s.tenant_id = n.tenant_id
              join rate_note_line x on x.debit_note_id = n.id and x.tenant_id = n.tenant_id
              left join purchase_invoice o on o.id = n.purchase_invoice_id and o.tenant_id = n.tenant_id
            union all
            -- Goods from another GSTIN of the business: credit once they are received (s.16(2)(b)). No purchase to block, so no id.
            select false, null, t.doc_no, t.doc_date, t.from_gstin, t.from_name, 0, l.taxable, l.cgst, l.sgst, l.igst, true, l.gst_rate
              from scope c
              join transfer_invoice t on t.tenant_id = c.tenant and t.to_company_id = c.company and t.status = 'POSTED'
              join stock_transfer st on st.id = t.transfer_id and st.tenant_id = t.tenant_id and st.status = 'RECEIVED'
                   and greatest(t.doc_date, (st.received_at at time zone 'Asia/Kolkata')::date) between c.d1 and c.d2
              join transfer_invoice_line l on l.invoice_id = t.id and l.tenant_id = t.tenant_id
            order by 4, 3""";

    public List<Outward> outward(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return jdbc.query(OUTWARD, GstReturnQueries::outward, tenantId, companyId, from, to);
    }

    public List<Inward> inward(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return jdbc.query(INWARD, (rs, i) -> new Inward(rs.getBoolean("note"), rs.getObject("invoice_id", UUID.class),
                rs.getString("invoice_no"), rs.getObject("date", LocalDate.class), rs.getString("gstin"),
                rs.getString("name"), rs.getBigDecimal("cess"), rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"),
                rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"),
                !Boolean.FALSE.equals(rs.getObject("input_credit", Boolean.class)), rs.getBigDecimal("gst_rate")), tenantId, companyId, from, to);
    }

    public List<Series> series(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select min(doc_no) as first, max(doc_no) as last, count(*) as total,
                       count(*) filter (where status = 'CANCELLED') as cancelled
                  from sales_invoice where tenant_id = ? and company_id = ? and doc_date between ? and ?
                   and status in ('POSTED', 'CANCELLED') and doc_no is not null
                 group by branch_id, fy_id
                union all
                select min(doc_no), max(doc_no), count(*), count(*) filter (where status = 'CANCELLED')
                  from transfer_invoice where tenant_id = ? and from_company_id = ? and doc_date between ? and ?
                 group by from_branch_id, fy_id order by 1""",
                (rs, i) -> new Series(rs.getString("first"), rs.getString("last"), rs.getLong("total"),
                        rs.getLong("cancelled")),
                tenantId, companyId, from, to, tenantId, companyId, from, to);
    }

    private static Outward outward(ResultSet rs, int i) throws SQLException {
        return new Outward(rs.getBoolean("note"), rs.getObject("doc_id", UUID.class), rs.getString("doc_no"),
                rs.getObject("doc_date", LocalDate.class), rs.getString("gstin"), rs.getString("pos"),
                rs.getBigDecimal("doc_total"), rs.getBigDecimal("original_total"), rs.getBigDecimal("cess"),
                rs.getString("hsn"), rs.getBigDecimal("qty"), rs.getBigDecimal("gst_rate"),
                rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"),
                rs.getBigDecimal("igst"));
    }
}
