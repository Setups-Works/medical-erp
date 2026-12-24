package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals.ModeTotal;
import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals.Totals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Sums of posted sales invoices, under the RLS tenant. */
@Repository
public class SalesFinanceQueries {

    private static final String POSTED = " from sales_invoice where tenant_id = :tenantId and status = 'POSTED' "
            + "and doc_date between :from and :to";

    private static final String ONE_BRANCH = " and (cast(:branchId as uuid) is null or branch_id = :branchId)";

    private final NamedParameterJdbcTemplate jdbc;

    SalesFinanceQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Totals totals(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select coalesce(sum(grand_total), 0) as total, "
                + "coalesce(sum(cgst_total + sgst_total + igst_total + cess_total), 0) as tax" + POSTED + ONE_BRANCH,
                range(tenantId, from, to).addValue("branchId", branchId),
                (rs, i) -> new Totals(rs.getBigDecimal("total"), rs.getBigDecimal("tax")));
    }

    public List<ModeTotal> byPaymentMode(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return jdbc.query("select payment_mode_label, count(*) as n, sum(grand_total) as total" + POSTED + ONE_BRANCH
                + " group by payment_mode_label order by sum(grand_total) desc, payment_mode_label",
                range(tenantId, from, to).addValue("branchId", branchId), (rs, i) -> new ModeTotal(rs.getString("payment_mode_label"),
                        rs.getLong("n"), rs.getBigDecimal("total")));
    }

    public com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals.DayFigures dayFigures(UUID tenantId, UUID branchId,
            LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select count(*) as n, "
                + "coalesce(sum(least(grand_total, greatest(0, tendered_total - change_due))), 0) as paid, "
                + "coalesce(sum(grand_total - least(grand_total, greatest(0, tendered_total - change_due))), 0) as credit"
                + POSTED + ONE_BRANCH, range(tenantId, from, to).addValue("branchId", branchId), (rs, i) -> new com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals.DayFigures(
                        rs.getLong("n"), rs.getBigDecimal("paid"), rs.getBigDecimal("credit")));
    }

    private static MapSqlParameterSource range(UUID tenantId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to));
    }

    public java.util.Map<com.setupsworks.marunthagam.common.money.GstSetOff.Head, BigDecimal> taxByHead(UUID tenantId,
            LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select coalesce(sum(igst_total), 0) as igst, coalesce(sum(cgst_total), 0) as cgst, "
                + "coalesce(sum(sgst_total), 0) as sgst, coalesce(sum(cess_total), 0) as cess" + POSTED,
                range(tenantId, from, to), (rs, i) -> java.util.Arrays.stream(com.setupsworks.marunthagam.common.money.GstSetOff.Head.values()).collect(
                        java.util.stream.Collectors.toMap(java.util.function.Function.identity(),
                                h -> money(rs, h.name().toLowerCase(java.util.Locale.ROOT)))));
    }

    private static BigDecimal money(java.sql.ResultSet rs, String column) {
        try {
            return rs.getBigDecimal(column);
        } catch (java.sql.SQLException e) {
            throw new org.springframework.jdbc.UncategorizedSQLException("tax by head", null, e);
        }
    }
}
