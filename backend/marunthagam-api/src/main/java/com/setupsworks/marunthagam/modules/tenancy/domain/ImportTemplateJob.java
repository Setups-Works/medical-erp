package com.setupsworks.marunthagam.modules.tenancy.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Dry-run validation record for a filled Excel import template (PLT-32).
 * Keeps the row-level error table and failed rows so the user can re-download only the bad rows.
 */
@Entity
@Table(name = "import_template_job")
public class ImportTemplateJob extends TenantAudited {

    public record RowError(int rowNumber, String columnKey, String columnLabel, String value, String code,
            String message) {
    }

    public record FailedRow(int rowNumber, Map<String, String> cells, List<String> messages) {
    }

    @Id
    private UUID id;

    @Column(name = "template_code", nullable = false, length = 40)
    private String templateCode;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "valid_rows", nullable = false)
    private int validRows;

    @Column(name = "failed_rows", nullable = false)
    private int failedRows;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "errors_json", nullable = false, columnDefinition = "jsonb")
    private List<RowError> errors = List.of();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "failed_rows_json", nullable = false, columnDefinition = "jsonb")
    private List<FailedRow> failedRowsData = List.of();

    protected ImportTemplateJob() {
    }

    public static ImportTemplateJob create(UUID tenantId, UUID userId, Instant now, String templateCode,
            String fileName, int totalRows, int validRows, List<RowError> errors, List<FailedRow> failedRowsData) {
        ImportTemplateJob job = new ImportTemplateJob();
        job.id = Uuids.v7();
        job.created(tenantId, userId, now);
        job.templateCode = templateCode;
        job.fileName = fileName;
        job.totalRows = totalRows;
        job.validRows = validRows;
        job.failedRows = failedRowsData.size();
        job.errors = List.copyOf(errors);
        job.failedRowsData = List.copyOf(failedRowsData);
        return job;
    }

    public UUID getId() {
        return id;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public String getFileName() {
        return fileName;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public int getValidRows() {
        return validRows;
    }

    public int getFailedRows() {
        return failedRows;
    }

    public List<RowError> getErrors() {
        return errors;
    }

    public List<FailedRow> getFailedRowsData() {
        return failedRowsData;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
