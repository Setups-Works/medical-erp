package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.GstFiling;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Tax lines of posted documents for one company (GSTIN) and period. Read-only: the documents belong to sales, purchase and
 * inventory, so these are PostgreSQL's own SQL without an entity. Every query names the tenant. Notes and returns carry
 * positive amounts.
 */
public interface GstReturnRepository extends Repository<GstFiling, GstFiling.Key> {

    /** One tax line of an outward document. {@code note} marks a credit note or return. */
    interface OutwardLine {
        boolean isNote();

        UUID getDocId();

        String getDocNo();

        LocalDate getDate();

        String getGstin();

        String getPos();

        BigDecimal getDocTotal();

        BigDecimal getOriginalTotal();

        BigDecimal getCess();

        String getHsn();

        BigDecimal getQty();

        BigDecimal getRate();

        BigDecimal getTaxable();

        BigDecimal getCgst();

        BigDecimal getSgst();

        BigDecimal getIgst();
    }

    /** One tax line of an inward document; {@code invoiceId} is the purchase the credit belongs to. */
    interface InwardLine {
        boolean isNote();

        UUID getInvoiceId();

        String getInvoiceNo();

        LocalDate getDate();

        String getGstin();

        String getSupplier();

        BigDecimal getCess();

        BigDecimal getTaxable();

        BigDecimal getCgst();

        BigDecimal getSgst();

        BigDecimal getIgst();

        Boolean getInputCredit();

        BigDecimal getRate();
    }

    /** The first and last number one branch used in a financial year. */
    interface SeriesLine {
        String getFirst();

        String getLast();

        long getTotal();

        long getCancelled();
    }

    /**
     * Posted sales invoices with their medicines, services and taxed charges (DOC-06: a charge is part of the supply, so it
     * goes under the HSN whose rate it took), credit notes, returns without a note yet, and goods sent to another GSTIN of
     * the business (a supply to a registered person). A note for goods taken back without their bill corrects no invoice, so
     * it is no GST credit note (rule 53(1A)).
     */
    @Query(nativeQuery = true, value = """
            with scope as (select cast(:tenantId as uuid) as tenant, cast(:companyId as uuid) as company,
                                  cast(:firstDay as date) as d1, cast(:lastDay as date) as d2)
            select false as note, s.id as "docId", s.doc_no as "docNo", s.doc_date as date, s.customer_gstin as gstin,
                   s.place_of_supply as pos, s.grand_total as "docTotal", s.grand_total as "originalTotal",
                   s.cess_total as cess, l.hsn, l.qty, l.gst_rate as rate, l.taxable, l.cgst, l.sgst, l.igst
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
            select false, t.id, t.doc_no, t.doc_date, t.to_gstin, t.place_of_supply, t.grand_total, t.grand_total, 0, l.hsn, l.qty,
                   l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst
              from scope c
              join transfer_invoice t on t.tenant_id = c.tenant and t.from_company_id = c.company and t.status = 'POSTED'
                   and t.doc_date between c.d1 and c.d2
              join transfer_invoice_line l on l.invoice_id = t.id and l.tenant_id = t.tenant_id
            order by 4, 3""")
    List<OutwardLine> outward(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("firstDay") LocalDate firstDay, @Param("lastDay") LocalDate lastDay);

    /**
     * Posted purchases, purchase returns, rate-difference notes, and goods from another GSTIN of the business: credit for
     * those once they are received (s.16(2)(b)), with no purchase to block, so no id.
     */
    @Query(nativeQuery = true, value = """
            with scope as (select cast(:tenantId as uuid) as tenant, cast(:companyId as uuid) as company,
                                  cast(:firstDay as date) as d1, cast(:lastDay as date) as d2)
            select false as note, p.id as "invoiceId", p.supplier_invoice_no as "invoiceNo",
                   coalesce(p.supplier_invoice_date, p.doc_date) as date, s.gstin, s.name as supplier, p.cess_total as cess,
                   l.taxable, l.cgst, l.sgst, l.igst, p.input_credit as "inputCredit", l.gst_rate as rate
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
            select false, null, t.doc_no, t.doc_date, t.from_gstin, t.from_name, 0, l.taxable, l.cgst, l.sgst, l.igst, true, l.gst_rate
              from scope c
              join transfer_invoice t on t.tenant_id = c.tenant and t.to_company_id = c.company and t.status = 'POSTED'
              join stock_transfer st on st.id = t.transfer_id and st.tenant_id = t.tenant_id and st.status = 'RECEIVED'
                   and greatest(t.doc_date, cast(st.received_at at time zone 'Asia/Kolkata' as date)) between c.d1 and c.d2
              join transfer_invoice_line l on l.invoice_id = t.id and l.tenant_id = t.tenant_id
            order by 4, 3""")
    List<InwardLine> inward(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("firstDay") LocalDate firstDay, @Param("lastDay") LocalDate lastDay);

    /** Posted and cancelled invoice numbers, of sales and of transfers. */
    @Query(nativeQuery = true, value = """
            select min(doc_no) as first, max(doc_no) as last, count(*) as total,
                   count(*) filter (where status = 'CANCELLED') as cancelled
              from sales_invoice where tenant_id = :tenantId and company_id = :companyId
               and doc_date between :firstDay and :lastDay and status in ('POSTED', 'CANCELLED') and doc_no is not null
             group by branch_id, fy_id
            union all
            select min(doc_no), max(doc_no), count(*), count(*) filter (where status = 'CANCELLED')
              from transfer_invoice where tenant_id = :tenantId and from_company_id = :companyId
               and doc_date between :firstDay and :lastDay
             group by from_branch_id, fy_id order by 1""")
    List<SeriesLine> series(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("firstDay") LocalDate firstDay, @Param("lastDay") LocalDate lastDay);
}
