package com.setupsworks.marunthagam.modules.imports.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Failed import jobs for the tenant health page (PLT-40): read only, always under one tenant. A failed job that was
 * run again and finished (a later job whose {@code rerun_of} is it and is COMPLETED) is not counted: it is mended.
 */
@Repository
public class ImportHealthStore {

    /** @param message the job's own user-safe sentence (never row values), may be null */
    public record Failed(UUID id, String fileName, Instant failedAt, String message) {
    }

    private static final String UNMENDED = """
            from import_job j
             where j.tenant_id = :tenantId and j.status = 'FAILED' and j.finished_at >= :since
               and not exists (select 1 from import_job r where r.tenant_id = j.tenant_id and r.rerun_of = j.id
                                  and r.status = 'COMPLETED')""";

    private final NamedParameterJdbcTemplate jdbc;

    ImportHealthStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countFailedSince(UUID tenantId, Instant since) {
        Long n = jdbc.queryForObject("select count(*) " + UNMENDED, params(tenantId, since), Long.class);
        return n == null ? 0 : n;
    }

    /** Oldest first. */
    public List<Failed> failedSince(UUID tenantId, Instant since, int limit) {
        return jdbc.query("select j.id, j.original_name, j.finished_at, j.message " + UNMENDED
                + " order by j.finished_at, j.id limit :limit", params(tenantId, since).addValue("limit", limit),
                (rs, n) -> new Failed(rs.getObject("id", UUID.class), rs.getString("original_name"),
                        rs.getTimestamp("finished_at").toInstant(), rs.getString("message")));
    }

    private static MapSqlParameterSource params(UUID tenantId, Instant since) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("since", Timestamp.from(since));
    }
}
