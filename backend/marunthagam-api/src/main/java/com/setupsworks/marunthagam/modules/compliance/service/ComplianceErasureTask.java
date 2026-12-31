package com.setupsworks.marunthagam.modules.compliance.service;

import java.sql.Date;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Customer health details are deleted when a business leaves; prescriptions are kept for the period the Drugs Rules set (PLT-37). */
@Component
class ComplianceErasureTask implements ErasureTask {

    private final NamedParameterJdbcTemplate jdbc;

    ComplianceErasureTask(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "CUSTOMER_HEALTH";
    }

    @Override
    public String label() {
        return "Customer health details (allergies, conditions)";
    }

    @Override
    public long erase(UUID tenantId) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        jdbc.update("delete from customer_health_access where tenant_id = :t", p);
        return jdbc.update("delete from customer_health where tenant_id = :t", p);
    }

    @Override
    public List<Retained> retained(UUID tenantId) {
        return jdbc.query("select count(*) as n, max(coalesce(rx_date, created_at::date)) as newest from prescription where tenant_id = :t", new MapSqlParameterSource("t", tenantId), rs -> {
            long n = rs.next() ? rs.getLong("n") : 0;
            Date newest = n > 0 ? rs.getDate("newest") : null;
            return n == 0 ? List.<Retained>of() : List.of(new Retained("DRUG_SALE_RECORDS", "Prescriptions and restricted-drug sale records", n, newest == null ? null : newest.toLocalDate()));
        });
    }
}
