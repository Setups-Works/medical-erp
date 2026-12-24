package com.setupsworks.marunthagam.modules.accounting.service;

import java.sql.Date;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Nothing is deleted here: vouchers and books of account are kept by law (PLT-37). */
@Component
class AccountingErasureTask implements ErasureTask {

    private final NamedParameterJdbcTemplate jdbc;

    AccountingErasureTask(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "BOOKS_OF_ACCOUNT";
    }

    @Override
    public String label() {
        return "Vouchers and books of account";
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
        return jdbc.query("select count(*) as n, max(voucher_date) as newest from voucher where tenant_id = :t", new MapSqlParameterSource("t", tenantId), rs -> {
            long n = rs.next() ? rs.getLong("n") : 0;
            Date newest = n > 0 ? rs.getDate("newest") : null;
            return n == 0 ? List.<Retained>of() : List.of(new Retained("BOOKS_OF_ACCOUNT", "Vouchers and books of account", n, newest == null ? null : newest.toLocalDate()));
        });
    }
}
