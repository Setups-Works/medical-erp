package com.setupsworks.marunthagam.modules.catalog.service;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeSeeder;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The sample medicines of a practice company (AUT-12) with their manufacturers and barcodes. */
@Component
@Order(20)
class PracticeItemSeeder implements PracticeSeeder {

    private final JdbcTemplate jdbc;

    PracticeItemSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void seed(Company c) {
        Timestamp now = Timestamp.from(c.now());
        Map<String, UUID> makers = new HashMap<>();
        for (Item i : c.items()) {
            UUID maker = makers.computeIfAbsent(i.manufacturer(), name -> {
                UUID id = Uuids.v7();
                jdbc.update("""
                        insert into manufacturer (id, tenant_id, name, created_at, created_by, updated_at, updated_by)
                        values (?, ?, ?, ?, ?, ?, ?)""", id, c.tenantId(), name, now, c.by(), now, c.by());
                return id;
            });
            jdbc.update("""
                    insert into item (id, tenant_id, code, name, composition, manufacturer_id, hsn_code, pack_type,
                                      pack_quantity, pack_label, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", i.id(), c.tenantId(), i.code(), i.name(),
                    i.composition(), maker, i.hsnCode(), i.packType(), i.packQuantity(), i.packLabel(), now, c.by(), now, c.by());
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, 'INTERNAL', ?, ?, ?, ?)""", Uuids.v7(), c.tenantId(), i.id(), i.barcode(), now, c.by(), now, c.by());
        }
    }
}
