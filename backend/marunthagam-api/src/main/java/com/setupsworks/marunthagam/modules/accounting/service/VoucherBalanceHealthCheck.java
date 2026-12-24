package com.setupsworks.marunthagam.modules.accounting.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

/** Unbalanced vouchers (ADM-14). Read only. */
@Component
class VoucherBalanceHealthCheck implements DataHealthCheck {

    private final NamedParameterJdbcTemplate jdbc;

    VoucherBalanceHealthCheck(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "UNBALANCED_VOUCHER";
    }

    @Override
    public String title() {
        return "Unbalanced vouchers";
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Finding> rows = new ArrayList<>();
        long[] total = { 0 };
        jdbc.query("""
                select v.voucher_type, v.voucher_date,
                       sum(case when e.side = 'DR' then e.amount else 0 end) as dr,
                       sum(case when e.side = 'CR' then e.amount else 0 end) as cr,
                       count(*) over () as total
                  from voucher v
                  join voucher_entry e on e.tenant_id = v.tenant_id and e.voucher_id = v.id
                 where v.tenant_id = :tenantId
                 group by v.id, v.voucher_type, v.voucher_date
                having sum(case when e.side = 'DR' then e.amount else -e.amount end) <> 0
                 order by v.voucher_date desc, v.id
                 limit :limit
""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit), rs -> {
                    total[0] = rs.getLong("total");
                    rows.add(new Finding(rs.getString("voucher_type") + " · " + rs.getString("voucher_date"),
                            "Debit " + rs.getBigDecimal("dr").toPlainString() + ", credit " + rs.getBigDecimal("cr").toPlainString(),
                            "/finance/day-book/"));
                });
        return new Found(total[0], rows);
    }
}
