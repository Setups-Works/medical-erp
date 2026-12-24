package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseFinanceTotals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseFinanceTotals} over {@code purchase_invoice}, under the RLS tenant. */
@Service
class PurchaseFinanceTotalsService implements PurchaseFinanceTotals {

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseFinanceTotalsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, LocalDate from, LocalDate to) {
        return totals(tenantId, null, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("""
                select coalesce(sum(grand_total), 0) as total,
                       coalesce(sum(cgst_total + sgst_total + igst_total + cess_total), 0) as tax
                  from purchase_invoice
                 where tenant_id = :tenantId and status = 'POSTED' and doc_date between :from and :to
                   and (cast(:branchId as uuid) is null or branch_id = :branchId)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                        .addValue("to", Date.valueOf(to)).addValue("branchId", branchId),
                (rs, i) -> new Totals(rs.getBigDecimal("total"), rs.getBigDecimal("tax")));
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<com.setupsworks.marunthagam.common.money.GstSetOff.Head, BigDecimal> taxByHead(UUID tenantId,
            LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select coalesce(sum(igst_total), 0) as igst, coalesce(sum(cgst_total), 0) as cgst, "
                + "coalesce(sum(sgst_total), 0) as sgst, coalesce(sum(cess_total), 0) as cess from purchase_invoice "
                + "where tenant_id = :tenantId and status = 'POSTED' and doc_date between :from and :to",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                        .addValue("to", Date.valueOf(to)), (rs, i) -> java.util.Arrays.stream(com.setupsworks.marunthagam.common.money.GstSetOff.Head.values()).collect(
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
