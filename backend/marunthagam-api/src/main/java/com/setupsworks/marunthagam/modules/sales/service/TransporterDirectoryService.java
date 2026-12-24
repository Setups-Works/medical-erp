package com.setupsworks.marunthagam.modules.sales.service;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link TransporterDirectory} over {@code transporter}: bound parameters, tenant filter plus RLS. */
@Service
class TransporterDirectoryService implements TransporterDirectory {

    private final NamedParameterJdbcTemplate jdbc;

    TransporterDirectoryService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TransporterRef> find(UUID tenantId, UUID id) {
        return jdbc.query("select id, name, is_active from transporter where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new TransporterRef(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getBoolean("is_active"))).stream().findFirst();
    }
}
