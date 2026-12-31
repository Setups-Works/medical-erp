package com.setupsworks.marunthagam.modules.sync.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;
import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Printer profiles and counters (with the profile each counter uses) are copied to a new branch (PLT-31). Computers (devices) are not: each is registered on its own machine. */
@Component
class CounterBranchCloner implements BranchCloner {

    private final NamedParameterJdbcTemplate jdbc;

    CounterBranchCloner(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "COUNTERS";
    }

    @Override
    public String label() {
        return "Counters and printer profiles";
    }

    @Override
    public String description() {
        return "Printer profiles and counters with the profile each uses and its POS columns. Computers are not copied: register each on its machine.";
    }

    @Override
    public long count(UUID tenantId, UUID branchId) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("b", branchId);
        return jdbc.queryForObject("select (select count(*) from printer_profile where tenant_id = :t and branch_id = :b) + (select count(*) from counter where tenant_id = :t and branch_id = :b)", p, Long.class);
    }

    @Override
    public Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now) {
        MapSqlParameterSource base = new MapSqlParameterSource("t", tenantId).addValue("to", target).addValue("now", Timestamp.from(now)).addValue("by", by);
        Map<UUID, UUID> profiles = new HashMap<>();
        long copied = 0;
        long skipped = 0;
        for (UUID id : jdbc.queryForList("select id from printer_profile where tenant_id = :t and branch_id = :b order by name", new MapSqlParameterSource("t", tenantId).addValue("b", source), UUID.class)) {
            UUID n = Uuids.v7();
            int rows = jdbc.update("insert into printer_profile (id, tenant_id, branch_id, name, paper_size_list, paper_size, copies, auto_cut, active, created_at, created_by, updated_at, updated_by) "
                    + "select :n, tenant_id, :to, name, paper_size_list, paper_size, copies, auto_cut, active, :now, :by, :now, :by from printer_profile where id = :id and tenant_id = :t on conflict do nothing",
                    new MapSqlParameterSource(base.getValues()).addValue("n", n).addValue("id", id));
            if (rows == 1) {
                profiles.put(id, n);
                copied++;
            } else {
                skipped++;
            }
        }
        List<UUID> counters = jdbc.queryForList("select id from counter where tenant_id = :t and branch_id = :b order by name", new MapSqlParameterSource("t", tenantId).addValue("b", source), UUID.class);
        for (UUID id : counters) {
            UUID profile = jdbc.queryForList("select printer_profile_id from counter where id = :id", new MapSqlParameterSource("id", id), UUID.class).stream().findFirst().orElse(null);
            int rows = jdbc.update("insert into counter (id, tenant_id, branch_id, name, printer_profile_id, has_cash_drawer, active, visible_line_columns, created_at, created_by, updated_at, updated_by) "
                    + "select :n, tenant_id, :to, name, :profile, has_cash_drawer, active, visible_line_columns, :now, :by, :now, :by from counter where id = :id and tenant_id = :t on conflict do nothing",
                    new MapSqlParameterSource(base.getValues()).addValue("n", Uuids.v7()).addValue("id", id).addValue("profile", profile == null ? null : profiles.get(profile)));
            if (rows == 1) {
                copied++;
            } else {
                skipped++;
            }
        }
        return new Outcome(copied, skipped, skipped > 0 ? skipped + " left out because the name is already used" : null);
    }
}
