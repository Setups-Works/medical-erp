package com.setupsworks.marunthagam.modules.purchase.service;

import java.sql.Date;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Nothing is deleted here: purchase bills are kept by law (PLT-37). */
@Component
class PurchaseErasureTask implements ErasureTask {

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseErasureTask(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "PURCHASE_DOCUMENTS";
    }

    @Override
    public String label() {
        return "Purchase bills";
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
        return jdbc.query("select count(*) as n, max(doc_date) as newest from purchase_invoice where tenant_id = :t", new MapSqlParameterSource("t", tenantId), rs -> {
            long n = rs.next() ? rs.getLong("n") : 0;
            Date newest = n > 0 ? rs.getDate("newest") : null;
            return n == 0 ? List.<Retained>of() : List.of(new Retained("GST_RECORDS", "Purchase bills", n, newest == null ? null : newest.toLocalDate()));
        });
    }
}
