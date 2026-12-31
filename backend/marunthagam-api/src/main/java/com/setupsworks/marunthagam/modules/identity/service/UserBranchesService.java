package com.setupsworks.marunthagam.modules.identity.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.UserBranches;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserBranchesService implements UserBranches {

    private final JdbcTemplate jdbc;

    UserBranchesService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> usable(UUID tenantId, UUID userId, Collection<UUID> branchIds) {
        if (userId == null) {
            return Set.of();
        }
        Boolean all = jdbc.queryForObject("""
                select exists (select 1 from user_role ur join role r on r.code = ur.role
                                where ur.user_id = ? and r.all_branches)""", Boolean.class, userId);
        if (Boolean.TRUE.equals(all)) {
            return new LinkedHashSet<>(branchIds);
        }
        Set<UUID> works = new LinkedHashSet<>(jdbc.queryForList(
                "select branch_id from user_branch where tenant_id = ? and user_id = ?", UUID.class, tenantId, userId));
        works.retainAll(branchIds);
        return works;
    }
}
