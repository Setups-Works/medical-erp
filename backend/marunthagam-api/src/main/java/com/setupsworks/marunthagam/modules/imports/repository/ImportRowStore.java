package com.setupsworks.marunthagam.modules.imports.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.imports.domain.RowStatus;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/** {@code import_row} over plain JDBC; tenant-filtered like {@link ImportJobStore}. JSON columns are passed as text. */
@Repository
public class ImportRowStore {

    /** A row to insert at validation: {@code errorsJson} is "[]" for a valid row. */
    public record NewRow(int rowNumber, RowStatus status, String valuesJson, String field, String errorCode,
            String errorMessage, String errorsJson) {
    }

    public record Row(UUID id, int rowNumber, RowStatus status, String valuesJson, String field, String errorCode,
            String errorMessage, String errorsJson, UUID entityId) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String COLUMNS = """
            id, row_number, status, raw_values::text as raw_values, field, error_code, error_message,
            errors::text as errors, entity_id""";

    private static final RowMapper<Row> MAPPER = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getInt("row_number"), RowStatus.valueOf(rs.getString("status")), rs.getString("raw_values"),
            rs.getString("field"), rs.getString("error_code"), rs.getString("error_message"), rs.getString("errors"),
            rs.getObject("entity_id", UUID.class));

    private final NamedParameterJdbcTemplate jdbc;

    ImportRowStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertAll(UUID tenantId, UUID jobId, List<NewRow> rows, UUID userId, Instant now) {
        if (rows.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = rows.stream().map(r -> new MapSqlParameterSource("id", Uuids.v7())
                .addValue("tenantId", tenantId).addValue("jobId", jobId).addValue("number", r.rowNumber())
                .addValue("status", r.status().name()).addValue("values", r.valuesJson())
                .addValue("field", r.field()).addValue("code", r.errorCode()).addValue("message", r.errorMessage())
                .addValue("errors", r.errorsJson()).addValue("now", Timestamp.from(now))
                .addValue("userId", userId)).toArray(SqlParameterSource[]::new);
        jdbc.batchUpdate("""
                insert into import_row (id, tenant_id, job_id, row_number, status, raw_values, field, error_code,
                                        error_message, errors, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :jobId, :number, :status, cast(:values as jsonb), :field, :code, :message,
                        cast(:errors as jsonb), :now, :userId, :now, :userId)""", batch);
    }

    public Page page(UUID tenantId, UUID jobId, RowStatus status, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("jobId", jobId)
                .addValue("status", status == null ? null : status.name()).addValue("offset", offset)
                .addValue("limit", limit);
        String where = " from import_row where tenant_id = :tenantId and job_id = :jobId "
                + "and (cast(:status as varchar) is null or status = :status)";
        Long total = jdbc.queryForObject("select count(*)" + where, p, Long.class);
        return new Page(jdbc.query("select " + COLUMNS + where + " order by row_number offset :offset limit :limit", p,
                MAPPER), total == null ? 0 : total);
    }

    /** Every row of one status, in file order (a job has at most the configured row limit). */
    public List<Row> all(UUID tenantId, UUID jobId, RowStatus status) {
        return jdbc.query("select " + COLUMNS + """

                  from import_row where tenant_id = :tenantId and job_id = :jobId and status = :status
                 order by row_number""", new MapSqlParameterSource("tenantId", tenantId).addValue("jobId", jobId)
                .addValue("status", status.name()), MAPPER);
    }

    public void markCreated(UUID tenantId, UUID rowId, UUID entityId, UUID userId, Instant now) {
        jdbc.update("""
                update import_row set status = 'CREATED', entity_id = :entityId, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", rowId).addValue("entityId", entityId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** A row that was valid at the dry run but isn't any more at commit. */
    public void markError(UUID tenantId, UUID rowId, String field, String code, String message, String errorsJson,
            UUID userId, Instant now) {
        jdbc.update("""
                update import_row set status = 'ERROR', field = :field, error_code = :code, error_message = :message,
                       errors = cast(:errors as jsonb), updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", rowId).addValue("field", field)
                        .addValue("code", code).addValue("message", message).addValue("errors", errorsJson)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }
}
