package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The GST rates and HSN codes of a practice company's sample medicines (AUT-12), from the first day of its books. */
@Component
@Order(10)
class PracticeTaxSeeder implements PracticeSeeder {

    private final JdbcTemplate jdbc;

    PracticeTaxSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void seed(Company c) {
        Timestamp now = Timestamp.from(c.now());
        Map<BigDecimal, UUID> rates = new TreeMap<>();
        Map<String, UUID> codes = new HashMap<>();
        for (Item item : c.items()) {
            UUID rate = rates.computeIfAbsent(item.gstRate(), r -> {
                UUID id = Uuids.v7();
                jdbc.update("""
                        insert into tax_rate (id, tenant_id, rate, valid_from, created_at, created_by, updated_at, updated_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?)""", id, c.tenantId(), r, c.from(), now, c.by(), now, c.by());
                return id;
            });
            codes.computeIfAbsent(item.hsnCode(), hsn -> {
                UUID id = Uuids.v7();
                jdbc.update("""
                        insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, created_at, created_by, updated_at, updated_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, c.tenantId(), hsn, rate, c.from(), now, c.by(), now, c.by());
                return id;
            });
        }
    }
}
