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
 * Read side of the HSN summary (GST-02). The documents, medicines and branches belong to sales, inventory, catalog and
 * tenancy, so these are PostgreSQL's own SQL without an entity. Every query names the tenant. Only POSTED invoices count: a
 * draft is not a supply, a cancelled invoice has been reversed. {@code companyId} and {@code branchId} count only without
 * their {@code any...} and are never null.
 */
public interface HsnSummaryRepository extends Repository<GstFiling, GstFiling.Key> {

    /** The lines of one medicine or service inside one HSN, unit and rate. */
    interface SoldLines {
        String getHsn();

        UUID getItemId();

        String getItemName();

        String getUnitCode();

        String getUnitLabel();

        BigDecimal getRate();

        long getLineCount();

        BigDecimal getQty();

        BigDecimal getFreeQty();

        BigDecimal getTaxable();

        BigDecimal getCgst();

        BigDecimal getSgst();

        BigDecimal getIgst();

        BigDecimal getLineTotal();
    }

    /** A branch to choose, with its company so the page can narrow one by the other. */
    interface BranchChoice {
        UUID getId();

        UUID getCompanyId();

        String getName();

        String getCode();

        boolean isHeadOffice();
    }

    /**
     * Medicines, services (POS-26: the SAC in place of the HSN), charges taxed on the invoice (DOC-06: part of the supply,
     * added to the medicine whose rate they took) and goods sent to another GSTIN of the business.
     */
    @Query(nativeQuery = true, value = """
            select i.hsn_code as hsn, l.item_id as "itemId", i.name as "itemName", u.code as "unitCode", u.name as "unitLabel",
                   l.gst_rate as rate, count(*) as "lineCount", sum(l.qty) as qty, sum(l.free_qty) as "freeQty",
                   sum(l.taxable) as taxable, sum(l.cgst) as cgst, sum(l.sgst) as sgst, sum(l.igst) as igst,
                   sum(l.line_total) as "lineTotal"
              from sales_line l
              join sales_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
              join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
              left join unit u on u.id = i.pack_unit_id and u.tenant_id = i.tenant_id
             where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :firstDay and :lastDay
               and (:anyCompany or s.company_id = :companyId)
               and (:anyBranch or s.branch_id = :branchId)
             group by i.hsn_code, l.item_id, i.name, u.code, u.name, l.gst_rate
            union all
            select l.sac_code, l.service_id, max(l.name), null, null, l.gst_rate, count(*), sum(l.qty), 0,
                   sum(l.taxable), sum(l.cgst), sum(l.sgst), sum(l.igst), sum(l.line_total)
              from sales_service_line l
              join sales_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
             where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :firstDay and :lastDay
               and (:anyCompany or s.company_id = :companyId)
               and (:anyBranch or s.branch_id = :branchId)
             group by l.sac_code, l.service_id, l.gst_rate
            union all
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
             where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :firstDay and :lastDay and x.gst_rate > 0
               and (:anyCompany or s.company_id = :companyId)
               and (:anyBranch or s.branch_id = :branchId)
             group by i.hsn_code, i.id, i.name, u.code, u.name, x.gst_rate
            union all
            select l.hsn, l.item_id, max(l.item_name), u.code, u.name, l.gst_rate, count(*), sum(l.qty), 0, sum(l.taxable),
                   sum(l.cgst), sum(l.sgst), sum(l.igst), sum(l.taxable + l.cgst + l.sgst + l.igst)
              from transfer_invoice_line l
              join transfer_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
              join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
              left join unit u on u.id = i.pack_unit_id and u.tenant_id = i.tenant_id
             where s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :firstDay and :lastDay
               and (:anyCompany or s.from_company_id = :companyId)
               and (:anyBranch or s.from_branch_id = :branchId)
             group by l.hsn, l.item_id, u.code, u.name, l.gst_rate""")
    List<SoldLines> lines(@Param("tenantId") UUID tenantId, @Param("firstDay") LocalDate firstDay,
            @Param("lastDay") LocalDate lastDay, @Param("anyCompany") boolean anyCompany,
            @Param("companyId") UUID companyId, @Param("anyBranch") boolean anyBranch, @Param("branchId") UUID branchId);

    /** Posted invoices of the period that have at least one line, and transfer invoices. */
    @Query(nativeQuery = true, value = """
            select (select count(*)
              from sales_invoice s
             where (exists (select 1 from sales_line l where l.invoice_id = s.id and l.tenant_id = s.tenant_id)
                    or exists (select 1 from sales_service_line v where v.invoice_id = s.id and v.tenant_id = s.tenant_id))
               and s.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :firstDay and :lastDay
               and (:anyCompany or s.company_id = :companyId)
               and (:anyBranch or s.branch_id = :branchId)) + (select count(*) from transfer_invoice t
             where t.tenant_id = :tenantId and t.status = 'POSTED' and t.doc_date between :firstDay and :lastDay
               and (:anyCompany or t.from_company_id = :companyId) and (:anyBranch or t.from_branch_id = :branchId))""")
    long countInvoices(@Param("tenantId") UUID tenantId, @Param("firstDay") LocalDate firstDay,
            @Param("lastDay") LocalDate lastDay, @Param("anyCompany") boolean anyCompany,
            @Param("companyId") UUID companyId, @Param("anyBranch") boolean anyBranch, @Param("branchId") UUID branchId);

    @Query(nativeQuery = true, value = "select count(*) from company where tenant_id = :tenantId and id = :id")
    long countCompanies(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query(nativeQuery = true, value = """
            select id, company_id as "companyId", name, code, is_head_office as "headOffice" from branch
             where tenant_id = :tenantId order by is_head_office desc, created_at, id""")
    List<BranchChoice> branches(@Param("tenantId") UUID tenantId);
}
