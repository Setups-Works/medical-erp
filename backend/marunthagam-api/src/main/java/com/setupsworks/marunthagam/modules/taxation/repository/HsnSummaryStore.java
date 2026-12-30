package com.setupsworks.marunthagam.modules.taxation.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.ItemLines;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read side of the HSN summary (GST-02). Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. It
 * reads sales (sales_invoice, sales_line), catalog (item, unit) and tenancy (branch) tables read-only, the way the other
 * report pages do: there is no facade for them yet. Only POSTED invoices count (a draft is not a supply; a cancelled
 * invoice has been reversed).
 */
@Repository
public class HsnSummaryStore {

    /** A branch the person may choose, with its company so the page can narrow one by the other. */
    public record BranchRow(UUID id, UUID companyId, String name, String code, boolean headOffice) {
    }

    private static final String FROM = """
              from sales_invoice s
             where (exists (select 1 from sales_line l where l.invoice_id = s.id and l.tenant_id = s.tenant_id)
                    or exists (select 1 from sales_service_line v where v.invoice_id = s.id and v.tenant_id = s.tenant_id))
               and s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :from and :to
               and (cast(:companyId as uuid) is null or s.company_id = :companyId)
               and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    HsnSummaryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Posted medicine and service lines (POS-26: SAC in place of HSN) summed per medicine inside each (HSN, unit, rate) group; the domain merges them into rows. */
    public List<ItemLines> lines(UUID tenantId, LocalDate from, LocalDate to, UUID companyId, UUID branchId) {
        return jdbc.query("""
                select i.hsn_code as hsn, l.item_id, i.name as item_name, u.code as unit_code, u.name as unit_label,
                       l.gst_rate, count(*) as line_count, sum(l.qty) as qty, sum(l.free_qty) as free_qty,
                       sum(l.taxable) as taxable, sum(l.cgst) as cgst, sum(l.sgst) as sgst, sum(l.igst) as igst,
                       sum(l.line_total) as line_total
                  from sales_line l
                  join sales_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                  left join unit u on u.id = i.pack_unit_id and u.tenant_id = i.tenant_id
                 where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :from and :to
                   and (cast(:companyId as uuid) is null or s.company_id = :companyId)
                   and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
                 group by i.hsn_code, l.item_id, i.name, u.code, u.name, l.gst_rate
                union all
                select l.sac_code, l.service_id, max(l.name), null, null, l.gst_rate, count(*), sum(l.qty), 0,
                       sum(l.taxable), sum(l.cgst), sum(l.sgst), sum(l.igst), sum(l.line_total)
                  from sales_service_line l
                  join sales_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
                 where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :from and :to
                   and (cast(:companyId as uuid) is null or s.company_id = :companyId)
                   and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
                 group by l.sac_code, l.service_id, l.gst_rate
                union all
                -- Charges taxed on the invoice (DOC-06) are part of the supply: added to the medicine whose rate they took.
                select i.hsn_code, i.id, i.name, u.code, u.name, x.gst_rate, 0, 0, 0, sum(x.amount),
                       sum(case when s.igst_total = 0 then x.gst_amount / 2 else 0 end),
                       sum(case when s.igst_total = 0 then x.gst_amount / 2 else 0 end),
                       sum(case when s.igst_total = 0 then 0 else x.gst_amount end), sum(x.amount + x.gst_amount)
                  from sales_invoice_charge x
                  join sales_invoice s on s.id = x.invoice_id and s.tenant_id = x.tenant_id
                  join lateral (select l.item_id from sales_line l where l.tenant_id = x.tenant_id and l.invoice_id = x.invoice_id
                                 order by l.gst_rate desc, l.line_no limit 1) top on true
                  join item i on i.id = top.item_id and i.tenant_id = x.tenant_id
                  left join unit u on u.id = i.pack_unit_id and u.tenant_id = i.tenant_id
                 where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :from and :to and x.gst_rate > 0
                   and (cast(:companyId as uuid) is null or s.company_id = :companyId)
                   and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
                 group by i.hsn_code, i.id, i.name, u.code, u.name, x.gst_rate
                union all
                -- Goods sent to another GSTIN of the business on a tax invoice.
                select l.hsn, l.item_id, max(l.item_name), u.code, u.name, l.gst_rate, count(*), sum(l.qty), 0, sum(l.taxable),
                       sum(l.cgst), sum(l.sgst), sum(l.igst), sum(l.taxable + l.cgst + l.sgst + l.igst)
                  from transfer_invoice_line l
                  join transfer_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                  left join unit u on u.id = i.pack_unit_id and u.tenant_id = i.tenant_id
                 where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :from and :to
                   and (cast(:companyId as uuid) is null or s.from_company_id = :companyId)
                   and (cast(:branchId as uuid) is null or s.from_branch_id = :branchId)
                 group by l.hsn, l.item_id, u.code, u.name, l.gst_rate
                """, params(tenantId, from, to, companyId, branchId),
                (rs, n) -> new ItemLines(rs.getString("hsn"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getString("unit_code"), rs.getString("unit_label"),
                        rs.getBigDecimal("gst_rate"), rs.getLong("line_count"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("free_qty"), rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"),
                        rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"), rs.getBigDecimal("line_total")));
    }

    /** Posted invoices in the range that have at least one line. */
    public long invoiceCount(UUID tenantId, LocalDate from, LocalDate to, UUID companyId, UUID branchId) {
        Long n = jdbc.queryForObject("select (select count(*) " + FROM + """
                ) + (select count(*) from transfer_invoice t
                 where t.tenant_id = :tenantId and t.status = 'POSTED' and t.doc_date between :from and :to
                   and (cast(:companyId as uuid) is null or t.from_company_id = :companyId)
                   and (cast(:branchId as uuid) is null or t.from_branch_id = :branchId))""",
                params(tenantId, from, to, companyId, branchId), Long.class);
        return n == null ? 0 : n;
    }

    public boolean companyExists(UUID tenantId, UUID companyId) {
        return exists("select 1 from company where tenant_id = :tenantId and id = :id", tenantId, companyId, null);
    }

    /** The branch exists for the tenant and, when a company is chosen too, belongs to it. */
    public boolean branchExists(UUID tenantId, UUID branchId, UUID companyId) {
        return exists("select 1 from branch where tenant_id = :tenantId and id = :id "
                + "and (cast(:companyId as uuid) is null or company_id = :companyId)", tenantId, branchId, companyId);
    }

    public List<BranchRow> branches(UUID tenantId) {
        return jdbc.query("""
                select id, company_id, name, code, is_head_office from branch where tenant_id = :tenantId
                 order by is_head_office desc, created_at, id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new BranchRow(rs.getObject("id", UUID.class), rs.getObject("company_id", UUID.class),
                        rs.getString("name"), rs.getString("code"), rs.getBoolean("is_head_office")));
    }

    private boolean exists(String sql, UUID tenantId, UUID id, UUID companyId) {
        return !jdbc.queryForList(sql, new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                .addValue("companyId", companyId), Integer.class).isEmpty();
    }

    private static MapSqlParameterSource params(UUID tenantId, LocalDate from, LocalDate to, UUID companyId,
            UUID branchId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to)).addValue("companyId", companyId).addValue("branchId", branchId);
    }
}
