package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CreditRules;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads the customers of the counter's offline copy (POS-15). */
@Repository
public class OfflineCustomerStore {

    public record Row(UUID id, String name, String phone, String gstin, String stateCode, CreditRules.Effective terms,
            Integer maxOpenBills, Integer maxBillAgeDays) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    OfflineCustomerStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> active(UUID tenantId, int limit) {
        return jdbc.query("""
                select p.id, p.name, p.phone, p.gstin, p.state_code, p.credit_limit, p.credit_days, g.credit_limit as group_limit,
                       g.credit_days as group_days, p.credit_max_open_bills, p.credit_max_bill_age_days
                  from party p
                  left join party_group g on g.id = p.party_group_id and g.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and p.party_type in ('CUSTOMER', 'RETAILER') and p.is_active
                   and p.merged_into_id is null
                 order by p.updated_at desc, p.id limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("phone"),
                        rs.getString("gstin"), rs.getString("state_code"),
                        CreditRules.effective((BigDecimal) rs.getObject("credit_limit"), (Integer) rs.getObject("credit_days"),
                                (BigDecimal) rs.getObject("group_limit"), (Integer) rs.getObject("group_days")),
                        (Integer) rs.getObject("credit_max_open_bills"), (Integer) rs.getObject("credit_max_bill_age_days")));
    }
}
