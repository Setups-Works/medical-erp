package com.setupsworks.marunthagam.modules.reporting.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.exit.ErasureTask;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Export centre history and schedules go when a business leaves (PLT-37); the exported files are copies of data that is erased or kept elsewhere. */
@Component
class ExportErasureTask implements ErasureTask {

    private final NamedParameterJdbcTemplate jdbc;

    ExportErasureTask(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "EXPORT_HISTORY";
    }

    @Override
    public String label() {
        return "Export centre history and schedules";
    }

    @Override
    public long erase(UUID tenantId) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        jdbc.update("update export_job set file_id = null where tenant_id = :t", p);
        return jdbc.update("delete from export_job where tenant_id = :t", p);
    }

    @Override
    public List<Retained> retained(UUID tenantId) {
        return List.of();
    }
}
