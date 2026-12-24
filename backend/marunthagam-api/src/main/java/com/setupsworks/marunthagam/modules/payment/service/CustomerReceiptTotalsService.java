package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptTotals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerReceiptTotals} over {@code customer_receipt}, under the RLS tenant. */
@Service
class CustomerReceiptTotalsService implements CustomerReceiptTotals {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerReceiptTotalsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal received(UUID tenantId, LocalDate from, LocalDate to) {
        return received(tenantId, null, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal received(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select coalesce(sum(amount), 0) from customer_receipt where tenant_id = :tenantId "
                + "and status in ('RECORDED', 'CLEARED') and receipt_date between :from and :to "
                + "and (cast(:branchId as uuid) is null or branch_id = :branchId)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                        .addValue("to", Date.valueOf(to)).addValue("branchId", branchId),
                BigDecimal.class);
    }
}
