package com.setupsworks.marunthagam.modules.identity.service;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.identity.api.PermissionHolders;
import com.setupsworks.marunthagam.modules.identity.api.StaffDirectory;

@Service
class StaffDirectoryService implements StaffDirectory {

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionHolders holders;

    StaffDirectoryService(NamedParameterJdbcTemplate jdbc, PermissionHolders holders) {
        this.jdbc = jdbc;
        this.holders = holders;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Person> withPermission(UUID tenantId, String permission) {
        List<UUID> ids = holders.activeUserIds(tenantId, permission);
        return ids.isEmpty() ? List.of() : jdbc.query(
                "select id, full_name, email from app_user where tenant_id = :t and id in (:ids) order by lower(full_name), id",
                new MapSqlParameterSource("t", tenantId).addValue("ids", ids),
                (rs, i) -> new Person(rs.getObject("id", UUID.class), rs.getString("full_name"), rs.getString("email")));
    }
}
