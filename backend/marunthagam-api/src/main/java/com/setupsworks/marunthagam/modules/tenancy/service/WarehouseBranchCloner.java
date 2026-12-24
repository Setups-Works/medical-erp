package com.setupsworks.marunthagam.modules.tenancy.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Warehouses of a branch and its default receiving and issuing warehouse are copied to a new branch (PLT-31). Stock is not: it moves by stock transfers. */
@Component
class WarehouseBranchCloner implements BranchCloner {

    private final NamedParameterJdbcTemplate jdbc;

    WarehouseBranchCloner(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "WAREHOUSES";
    }

    @Override
    public String label() {
        return "Warehouses and defaults";
    }

    @Override
    public String description() {
        return "Warehouse codes, names and cold-room flags, and which is the default for receiving and issuing. Stock is not copied.";
    }

    @Override
    public long count(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("select count(*) from warehouse where tenant_id = :t and branch_id = :b", new MapSqlParameterSource("t", tenantId).addValue("b", branchId), Long.class);
    }

    @Override
    public Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now) {
        Map<UUID, UUID> map = new HashMap<>();
        for (UUID id : jdbc.queryForList("select id from warehouse where tenant_id = :t and branch_id = :b order by code", new MapSqlParameterSource("t", tenantId).addValue("b", source), UUID.class)) {
            UUID n = Uuids.v7();
            jdbc.update("insert into warehouse (id, tenant_id, branch_id, code, name, cold_room, is_active, created_at, created_by, updated_at, updated_by) select :n, tenant_id, :to, code, name, cold_room, is_active, :now, :by, :now, :by from warehouse where id = :id and tenant_id = :t",
                    new MapSqlParameterSource("n", n).addValue("to", target).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("id", id).addValue("t", tenantId));
            map.put(id, n);
        }
        jdbc.query("select default_in_warehouse_id, default_out_warehouse_id from branch_warehouse_setting where tenant_id = :t and branch_id = :b", new MapSqlParameterSource("t", tenantId).addValue("b", source), rs -> {
            UUID in = map.get(rs.getObject(1, UUID.class));
            UUID out = map.get(rs.getObject(2, UUID.class));
            if (in != null || out != null) {
                jdbc.update("insert into branch_warehouse_setting (id, tenant_id, branch_id, default_in_warehouse_id, default_out_warehouse_id, created_at, created_by, updated_at, updated_by) values (:id, :t, :to, :in, :out, :now, :by, :now, :by) on conflict do nothing",
                        new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("to", target).addValue("in", in).addValue("out", out).addValue("now", Timestamp.from(now)).addValue("by", by));
            }
        });
        return new Outcome(map.size(), 0, null);
    }
}
