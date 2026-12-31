package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory.BatchFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory.BatchSalesRow;
import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory.RecipientRow;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read models for batch traceability: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Posted invoices, batched lines only. */
@Repository
public class SalesBatchQueries {

    private static final String BASE = """
              from sales_line l
              join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and i.status = 'POSTED' and l.batch_no is not null
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)""";

    private static final String SEARCH = """

               and (cast(:pattern as text) is null or lower(l.batch_no) like :pattern escape '\\'
                    or lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')""";

    private static final String ONE_BATCH = """

               and l.item_id = :itemId and lower(l.batch_no) = lower(:batchNo)""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesBatchQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long batchesCount(UUID tenantId, BatchFilter f) {
        Long n = jdbc.queryForObject("select count(*) from (select 1 " + BASE + SEARCH
                + " group by l.item_id, lower(l.batch_no)) b", params(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Latest sale first, then medicine and batch number; ties by ids so pages never overlap. */
    public List<BatchSalesRow> batches(UUID tenantId, BatchFilter f, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select m.id, m.code, m.name, (array_agg(l.batch_no order by i.doc_date desc, l.id))[1] as batch_no, max(l.expiry_date) as expiry_date,
                       sum(l.qty) as qty, sum(l.free_qty) as free_qty, count(distinct l.invoice_id) as invoices,
                       max(i.doc_date) as last_sold
                """ + BASE + SEARCH + """

                 group by m.id, m.code, m.name, lower(l.batch_no)
                 order by max(i.doc_date) desc, lower(m.name), lower(l.batch_no), m.id offset :offset limit :limit""", p,
                (rs, n) -> new BatchSalesRow(rs.getObject("id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getString("batch_no"), local(rs.getDate("expiry_date")),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getLong("invoices"),
                        local(rs.getDate("last_sold"))));
    }

    public long recipientsCount(UUID tenantId, UUID itemId, String batchNo, BatchFilter f) {
        Long n = jdbc.queryForObject("select count(*) " + BASE + ONE_BATCH, one(tenantId, itemId, batchNo, f),
                Long.class);
        return n == null ? 0 : n;
    }

    /** Newest invoice first; ties by line id. The customer is the invoice's snapshot name, else the party's, else none (walk-in). */
    public List<RecipientRow> recipients(UUID tenantId, UUID itemId, String batchNo, BatchFilter f, int offset,
            int limit) {
        MapSqlParameterSource p = one(tenantId, itemId, batchNo, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select i.id as invoice_id, i.doc_no, i.doc_date, b.name as branch_name, i.party_id,
                       coalesce(i.customer_name, cu.name) as customer_name, i.customer_gstin, l.qty, l.free_qty
                  from sales_line l
                  join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                  left join party cu on cu.id = i.party_id and cu.tenant_id = i.tenant_id
                 where l.tenant_id = :tenantId and i.status = 'POSTED' and l.batch_no is not null
                   and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                   and (cast(:from as date) is null or i.doc_date >= :from)
                   and (cast(:to as date) is null or i.doc_date <= :to)
                   and l.item_id = :itemId and lower(l.batch_no) = lower(:batchNo)
                 order by i.doc_date desc, i.doc_no desc, l.id offset :offset limit :limit""", p,
                (rs, n) -> new RecipientRow(rs.getObject("invoice_id", UUID.class), rs.getString("doc_no"),
                        local(rs.getDate("doc_date")), rs.getString("branch_name"),
                        rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                        rs.getString("customer_gstin"), rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty")));
    }

    private static java.time.LocalDate local(Date d) {
        return d == null ? null : d.toLocalDate();
    }

    private static MapSqlParameterSource one(UUID tenantId, UUID itemId, String batchNo, BatchFilter f) {
        return params(tenantId, f).addValue("itemId", itemId).addValue("batchNo", batchNo);
    }

    private static MapSqlParameterSource params(UUID tenantId, BatchFilter f) {
        return new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", f.branchId(), java.sql.Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), java.sql.Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), java.sql.Types.DATE)
                .addValue("pattern", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                        .replace("%", "\\%").replace("_", "\\_") + "%", java.sql.Types.VARCHAR);
    }
}
