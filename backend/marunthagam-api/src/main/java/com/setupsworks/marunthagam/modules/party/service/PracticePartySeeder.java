package com.setupsworks.marunthagam.modules.party.service;

import java.sql.Timestamp;

import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The sample supplier and customer of a practice company (AUT-12). */
@Component
@Order(30)
class PracticePartySeeder implements PracticeSeeder {

    private final JdbcTemplate jdbc;

    PracticePartySeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void seed(Company c) {
        Timestamp now = Timestamp.from(c.now());
        for (Party p : c.parties()) {
            jdbc.update("""
                    insert into party (id, tenant_id, party_type, code, name, state_code, credit_days, created_at, created_by,
                                       updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", p.id(), c.tenantId(), p.type(), p.code(), p.name(),
                    c.stateCode(), p.creditDays(), now, c.by(), now, c.by());
        }
    }
}
