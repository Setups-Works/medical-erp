package com.setupsworks.marunthagam.modules.purchase.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCheck;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Practice tour (AUT-12): the first purchase was posted. */
@Component
class PracticePurchaseCheck implements PracticeCheck {

    private final JdbcTemplate jdbc;

    PracticePurchaseCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String step() {
        return "PURCHASE";
    }

    @Override
    public Optional<Instant> doneAt(UUID practiceTenantId) {
        return Optional.ofNullable(jdbc.queryForObject("select min(posted_at) from purchase_invoice where tenant_id = ?",
                Timestamp.class, practiceTenantId)).map(Timestamp::toInstant);
    }
}
