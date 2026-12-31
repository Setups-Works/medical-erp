package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCheck;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Practice tour (AUT-12): the first bill was saved. */
@Component
class PracticeBillCheck implements PracticeCheck {

    private final JdbcTemplate jdbc;

    PracticeBillCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String step() {
        return "BILL";
    }

    @Override
    public Optional<Instant> doneAt(UUID practiceTenantId) {
        return Optional.ofNullable(jdbc.queryForObject("select min(posted_at) from sales_invoice where tenant_id = ?",
                Timestamp.class, practiceTenantId)).map(Timestamp::toInstant);
    }
}
