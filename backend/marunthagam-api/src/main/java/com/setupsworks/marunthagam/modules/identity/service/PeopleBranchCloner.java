package com.setupsworks.marunthagam.modules.identity.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** People who work at the source branch also get access to the new branch, keeping their role (PLT-31). Roles and their permissions are the business's own, already shared by every branch. */
@Component
class PeopleBranchCloner implements BranchCloner {

    private final NamedParameterJdbcTemplate jdbc;

    PeopleBranchCloner(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "PEOPLE";
    }

    @Override
    public String label() {
        return "People with access";
    }

    @Override
    public String description() {
        return "Everyone who works at the source branch also gets access to the new one, with the same role. Roles themselves are shared by every branch already.";
    }

    @Override
    public boolean mergeable() {
        return true;
    }

    @Override
    public long count(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("select count(*) from user_branch ub join app_user u on u.id = ub.user_id where ub.tenant_id = :t and ub.branch_id = :b and u.status = 'ACTIVE'", new MapSqlParameterSource("t", tenantId).addValue("b", branchId), Long.class);
    }

    @Override
    public Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now) {
        int rows = jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at, created_by) select ub.user_id, ub.tenant_id, :to, :now, :by from user_branch ub join app_user u on u.id = ub.user_id "
                + "where ub.tenant_id = :t and ub.branch_id = :from and u.status = 'ACTIVE' on conflict do nothing",
                new MapSqlParameterSource("t", tenantId).addValue("from", source).addValue("to", target).addValue("now", Timestamp.from(now)).addValue("by", by));
        long total = count(tenantId, source);
        return new Outcome(rows, total - rows, total - rows > 0 ? (total - rows) + " already had access" : null);
    }
}
