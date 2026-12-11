package com.setupsworks.meno.modules.purchase.service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.modules.purchase.api.PurchaseFinanceTotals;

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
        return jdbc.queryForObject("""
                select coalesce(sum(grand_total), 0) as total,
                       coalesce(sum(cgst_total + sgst_total + igst_total + cess_total), 0) as tax
                  from purchase_invoice
                 where tenant_id = :tenantId and status = 'POSTED' and doc_date between :from and :to""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                        .addValue("to", Date.valueOf(to)),
                (rs, i) -> new Totals(rs.getBigDecimal("total"), rs.getBigDecimal("tax")));
    }
}
