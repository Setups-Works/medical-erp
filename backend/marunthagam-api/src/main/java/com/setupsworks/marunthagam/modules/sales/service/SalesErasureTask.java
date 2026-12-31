package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Date;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Nothing is deleted here: tax invoices are kept by law (PLT-37). */
@Component
class SalesErasureTask implements ErasureTask {

    private final NamedParameterJdbcTemplate jdbc;

    SalesErasureTask(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "SALES_DOCUMENTS";
    }

    @Override
    public String label() {
        return "Sales invoices";
    }

    @Override
    public boolean erases() {
        return false;
    }

    @Override
    public long erase(UUID tenantId) {
        return 0;
    }

    @Override
    public List<Retained> retained(UUID tenantId) {
        return jdbc.query("select count(*) as n, max(doc_date) as newest from sales_invoice where tenant_id = :t", new MapSqlParameterSource("t", tenantId), rs -> {
            long n = rs.next() ? rs.getLong("n") : 0;
            Date newest = n > 0 ? rs.getDate("newest") : null;
            return n == 0 ? List.<Retained>of() : List.of(new Retained("GST_RECORDS", "Tax invoices", n, newest == null ? null : newest.toLocalDate()));
        });
    }
}
