package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.CreditNoteTotals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CreditNoteTotals} over {@code sales_credit_note}, under the RLS tenant. */
@Service
class CreditNoteTotalsService implements CreditNoteTotals {

    private final NamedParameterJdbcTemplate jdbc;

    CreditNoteTotalsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal salesReturns(UUID tenantId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select coalesce(sum(grand_total), 0) from sales_credit_note where tenant_id = :tenantId "
                + "and status = 'POSTED' and note_date between :from and :to",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                        .addValue("to", Date.valueOf(to)),
                BigDecimal.class);
    }
}
