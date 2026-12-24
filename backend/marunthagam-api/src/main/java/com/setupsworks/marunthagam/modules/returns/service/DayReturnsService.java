package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.DayReturns;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Posted sales returns of one day, under the RLS tenant. */
@Service
class DayReturnsService implements DayReturns {

    private final NamedParameterJdbcTemplate jdbc;

    DayReturnsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Posted posted(UUID tenantId, Collection<UUID> branchIds, LocalDate day) {
        if (branchIds.isEmpty()) {
            return new Posted(0, BigDecimal.ZERO);
        }
        return jdbc.queryForObject("select count(*) as n, coalesce(sum(grand_total), 0) as total from sales_return "
                        + "where tenant_id = :tenantId and status = 'POSTED' and return_date = :day "
                        + "and branch_id in (:branches)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("day", Date.valueOf(day))
                        .addValue("branches", branchIds),
                (rs, i) -> new Posted(rs.getLong("n"), rs.getBigDecimal("total")));
    }
}
