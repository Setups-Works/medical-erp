package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** One day's posted retail bills for the Retail dashboard, under the RLS tenant and limited to the given branches. */
@Repository
public class RetailDayQueries {

    private static final String BILLS = " i.tenant_id = :tenantId and i.status = 'POSTED' and i.sale_type = 'RETAIL' "
            + "and i.doc_date = :day and i.branch_id in (:branches)";

    public record Bills(long count, BigDecimal total) {
    }

    public record Amount(String label, BigDecimal amount) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    RetailDayQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Bills bills(UUID tenantId, Collection<UUID> branchIds, LocalDate day) {
        return jdbc.queryForObject("select count(*) as n, coalesce(sum(i.grand_total), 0) as total "
                        + "from sales_invoice i where" + BILLS, params(tenantId, branchIds, day),
                (rs, n) -> new Bills(rs.getLong("n"), rs.getBigDecimal("total")));
    }

    /** Money taken at the bill per tender, biggest first. CREDIT is not money taken, so it is left out. */
    public List<Amount> collections(UUID tenantId, Collection<UUID> branchIds, LocalDate day) {
        return jdbc.query("select coalesce(o.label, p.tender) as label, sum(p.amount) as amount "
                        + "from sales_payment p join sales_invoice i on i.id = p.invoice_id and i.tenant_id = p.tenant_id "
                        + "left join lookup_option o on o.list_code = 'pos_tender' and o.code = p.tender "
                        + "where p.tenant_id = :tenantId and p.tender <> 'CREDIT' and" + BILLS
                        + " group by coalesce(o.label, p.tender) order by sum(p.amount) desc, 1",
                params(tenantId, branchIds, day),
                (rs, n) -> new Amount(rs.getString("label"), rs.getBigDecimal("amount")));
    }

    /** Medicines by line value, biggest first. */
    public List<Amount> topItems(UUID tenantId, Collection<UUID> branchIds, LocalDate day, int limit) {
        return jdbc.query("select max(l.item_name) as label, sum(l.line_total) as amount "
                        + "from sales_line l join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id "
                        + "where l.tenant_id = :tenantId and" + BILLS
                        + " group by l.item_id order by sum(l.line_total) desc, 1 limit :limit",
                params(tenantId, branchIds, day).addValue("limit", limit),
                (rs, n) -> new Amount(rs.getString("label"), rs.getBigDecimal("amount")));
    }

    private static MapSqlParameterSource params(UUID tenantId, Collection<UUID> branchIds, LocalDate day) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("day", Date.valueOf(day))
                .addValue("branches", branchIds);
    }
}
