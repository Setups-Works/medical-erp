package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.api.ChequeStatusTotals;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeStore;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ChequeStatusTotals} over the cheque register and {@code customer_receipt}, under the RLS tenant. */
@Service
class ChequeStatusTotalsService implements ChequeStatusTotals {

    private final ChequeStore cheques;
    private final NamedParameterJdbcTemplate jdbc;

    ChequeStatusTotalsService(ChequeStore cheques, NamedParameterJdbcTemplate jdbc) {
        this.cheques = cheques;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Totals totals(UUID tenantId, LocalDate today) {
        Object[] out = cheques.registerSummary(tenantId);
        return jdbc.queryForObject("""
                select count(*) filter (where status = 'RECORDED'), coalesce(sum(amount) filter (where status = 'RECORDED'), 0),
                       count(*) filter (where status = 'RECORDED' and cheque_date > :today), coalesce(sum(amount) filter (where status = 'RECORDED' and cheque_date > :today), 0),
                       count(*) filter (where status = 'CLEARED')
                  from customer_receipt where tenant_id = :tenantId and cheque_no is not null""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("today", Date.valueOf(today)),
                (rs, n) -> new Totals((long) out[0], (BigDecimal) out[3], (long) out[1], (long) out[2], rs.getLong(1), rs.getBigDecimal(2), rs.getLong(3), rs.getBigDecimal(4), rs.getLong(5)));
    }
}
