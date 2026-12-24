package com.setupsworks.marunthagam.modules.catalog.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Racks and shelves of a branch are copied to a new branch (PLT-31); the items on them are not, stock stays where it is. */
@Component
class RackBranchCloner implements BranchCloner {

    private final NamedParameterJdbcTemplate jdbc;

    RackBranchCloner(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "RACKS";
    }

    @Override
    public String label() {
        return "Racks and shelves";
    }

    @Override
    public String description() {
        return "The rack codes, names and shelf notes. Which items sit on them is not copied.";
    }

    @Override
    public long count(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("select count(*) from rack where tenant_id = :t and branch_id = :b", new MapSqlParameterSource("t", tenantId).addValue("b", branchId), Long.class);
    }

    @Override
    public Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now) {
        List<UUID> ids = jdbc.queryForList("select id from rack where tenant_id = :t and branch_id = :b order by code", new MapSqlParameterSource("t", tenantId).addValue("b", source), UUID.class);
        for (UUID id : ids) {
            jdbc.update("insert into rack (id, tenant_id, branch_id, code, name, shelf_note, is_active, created_at, created_by, updated_at, updated_by) select :n, tenant_id, :to, code, name, shelf_note, is_active, :now, :by, :now, :by from rack where id = :id and tenant_id = :t",
                    new MapSqlParameterSource("n", Uuids.v7()).addValue("to", target).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("id", id).addValue("t", tenantId));
        }
        return new Outcome(ids.size(), 0, null);
    }
}
