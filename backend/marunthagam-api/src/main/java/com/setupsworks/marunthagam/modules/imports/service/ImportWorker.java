package com.setupsworks.marunthagam.modules.imports.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;
import com.setupsworks.marunthagam.modules.imports.api.NewMaster;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.modules.imports.domain.ColumnMapping;
import com.setupsworks.marunthagam.modules.imports.domain.ImportStatus;
import com.setupsworks.marunthagam.modules.imports.domain.RowStatus;
import com.setupsworks.marunthagam.modules.imports.domain.TabularReader;
import com.setupsworks.marunthagam.modules.imports.repository.ImportJobStore;
import com.setupsworks.marunthagam.modules.imports.repository.ImportJobStore.Job;
import com.setupsworks.marunthagam.modules.imports.repository.ImportRowStore;
import com.setupsworks.marunthagam.modules.imports.repository.ImportSourceStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The two slow steps of a job, run on a worker thread under the job's tenant:
 * <ul>
 * <li>{@link #validate}: the dry run. Reads the stored file, checks every row with the handler and writes only
 * {@code import_row}s and the job's counts. The masters are untouched.</li>
 * <li>{@link #commit}: creates the valid rows through the handler, all in ONE transaction, so a failure leaves none
 * of them behind. Each row runs in a savepoint: a row that became a duplicate since the dry run turns into an error
 * row instead of aborting the others. The rows are checked again first, for the same reason.</li>
 * </ul>
 */
@Service
public class ImportWorker {

    private static final int BATCH = 500;
    private static final TypeReference<Map<String, String>> STRINGS = new TypeReference<>() { };

    private final ImportJobStore jobs;
    private final ImportRowStore rows;
    private final ImportHandlers handlers;
    private final ImportProperties properties;
    private final FileStore files;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;
    private final DataSource dataSource;
    private final ImportSourceStore sources;

    ImportWorker(ImportJobStore jobs, ImportRowStore rows, ImportHandlers handlers, ImportProperties properties,
            FileStore files, AuditRecorder audit, JsonMapper json, Clock clock, DataSource dataSource,
            ImportSourceStore sources) {
        this.jobs = jobs;
        this.rows = rows;
        this.handlers = handlers;
        this.properties = properties;
        this.files = files;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
        this.dataSource = dataSource;
        this.sources = sources;
    }

    /** UPLOADED to VALIDATING in its own short transaction, so the screen shows "checking". False: not ours to run. */
    @Transactional
    public boolean claimValidation(UUID jobId) {
        UUID tenantId = TenantContext.requireTenantId();
        return jobs.transition(tenantId, jobId, ImportStatus.UPLOADED, ImportStatus.VALIDATING,
                TenantContext.userId().orElse(null), clock.instant());
    }

    @Transactional
    public void validate(UUID jobId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Job job = jobs.find(tenantId, jobId, true).orElseThrow();
        if (job.status() != ImportStatus.VALIDATING) {
            return;
        }
        ImportHandler handler = handlers.find(job.type()).orElseThrow(
                () -> new IllegalStateException("No import handler for type " + job.type()));
        StoredFileContent file = files.get(job.fileId()).orElseThrow();
        TabularReader.Table table = TabularReader.read(file.bytes(), file.info().kind(), properties.maxRows());
        ColumnMapping mapping = ColumnMapping.of(handler.columns(), table.header(),
                job.source() == null ? Map.of() : sources.aliases(job.source(), job.type()));

        List<String> warnings = new ArrayList<>();
        if (!mapping.ignoredColumns().isEmpty()) {
            warnings.add("Ignored columns: " + String.join(", ", mapping.ignoredColumns()) + ".");
        }
        if (table.blankRows() > 0) {
            warnings.add(table.blankRows() + " empty row(s) were skipped.");
        }

        Map<String, Integer> firstRowOfKey = new HashMap<>();
        // What "will be created": one entry per kind and name (case ignored), with how many rows want it.
        Map<String, Map<String, Object>> masters = new LinkedHashMap<>();
        List<ImportRowStore.NewRow> batch = new ArrayList<>(BATCH);
        Instant now = clock.instant();
        int valid = 0;
        int errors = 0;
        for (TabularReader.SheetRow raw : table.rows()) {
            ImportRow row = mapping.row(raw).withCreateMissing(job.createMissing());
            List<RowError> problems = new ArrayList<>(handler.validate(row));
            if (problems.isEmpty()) {
                // Only a row that would be created claims its keys: a later row repeating it is the duplicate.
                for (DuplicateKey key : handler.duplicateKeys(row)) {
                    Integer first = firstRowOfKey.putIfAbsent(key.field() + "\u0000" + key.key(), row.rowNumber());
                    if (first != null) {
                        problems.add(new RowError(key.field(), "IMPORTS_DUPLICATE_IN_FILE",
                                "Same as row " + first + " in this file."));
                    }
                }
            }
            if (problems.isEmpty()) {
                valid++;
                for (NewMaster m : handler.newMasters(row)) {
                    Map<String, Object> entry = masters.computeIfAbsent(
                            m.kind() + "\u0000" + m.name().toLowerCase(Locale.ROOT),
                            k -> new LinkedHashMap<>(Map.of("kind", m.kind(), "name", m.name(), "rows", 0)));
                    entry.put("rows", (Integer) entry.get("rows") + 1);
                }
                batch.add(new ImportRowStore.NewRow(row.rowNumber(), RowStatus.VALID, toJson(row.values()), null, null,
                        null, "[]"));
            } else {
                errors++;
                batch.add(errorRow(row, problems));
            }
            if (batch.size() >= BATCH) {
                rows.insertAll(tenantId, jobId, batch, userId, now);
                batch.clear();
            }
        }
        rows.insertAll(tenantId, jobId, batch, userId, now);
        int total = table.rows().size();
        if (!jobs.markValidated(tenantId, jobId, total, valid, errors, toJson(warnings),
                toJson(List.copyOf(masters.values())), userId, clock.instant())) {
            throw new IllegalStateException("Import job " + jobId + " left VALIDATING while it was being checked");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.IMPORT_JOB, jobId,
                "Checked import file " + job.originalName())
                .after(Map.of("status", ImportStatus.VALIDATED.name(), "totalRows", total, "validRows", valid,
                        "errorRows", errors)));
    }

    /** COMMITTING to COMPLETED in one transaction; a no-op when the job isn't COMMITTING (a repeated approve). */
    @Transactional
    public void commit(UUID jobId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Job job = jobs.find(tenantId, jobId, true).orElseThrow();
        if (job.status() != ImportStatus.COMMITTING) {
            return;
        }
        ImportHandler handler = handlers.find(job.type()).orElseThrow(
                () -> new IllegalStateException("No import handler for type " + job.type()));
        Instant now = clock.instant();
        int created = 0;
        for (ImportRowStore.Row stored : rows.all(tenantId, jobId, RowStatus.VALID)) {
            ImportRow row = new ImportRow(stored.rowNumber(), values(stored.valuesJson()), job.createMissing());
            List<RowError> problems = handler.validate(row);
            UUID entityId = null;
            if (problems.isEmpty()) {
                try {
                    entityId = createInSavepoint(handler, row);
                } catch (ImportRowRejected e) {
                    problems = e.errors();
                } catch (DuplicateKeyException e) {
                    problems = List.of(new RowError(null, "IMPORTS_DUPLICATE_EXISTS",
                            "This record was added by someone else while the import was waiting."));
                }
            }
            if (entityId != null) {
                rows.markCreated(tenantId, stored.id(), entityId, userId, now);
                created++;
            } else {
                ImportRowStore.NewRow e = errorRow(row, problems);
                rows.markError(tenantId, stored.id(), e.field(), e.errorCode(), e.errorMessage(), e.errorsJson(),
                        userId, now);
            }
        }
        int skipped = job.totalRows() - created;
        if (!jobs.markCompleted(tenantId, jobId, created, created, skipped, userId, clock.instant())) {
            throw new IllegalStateException("Import job " + jobId + " left COMMITTING while it was being created");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.IMPORT_JOB, jobId,
                "Imported " + created + " of " + job.totalRows() + " rows from " + job.originalName())
                .after(Map.of("status", ImportStatus.COMPLETED.name(), "createdRows", created, "skippedRows", skipped)));
    }

    /** The job could not be processed: FAILED with a user-safe reason, in a transaction of its own. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(UUID jobId, String message) {
        UUID tenantId = TenantContext.requireTenantId();
        if (jobs.markFailed(tenantId, jobId, message, TenantContext.userId().orElse(null), clock.instant())) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.IMPORT_JOB, jobId, "Import failed")
                    .after(Map.of("status", ImportStatus.FAILED.name(), "message", message)));
        }
    }

    /**
     * Creates one row inside a JDBC savepoint of the commit transaction: if it fails (a duplicate that appeared since
     * the dry run), only this row is rolled back and the transaction, with the rows already created, stays usable
     * (PostgreSQL otherwise aborts the whole transaction after one failed statement). The JPA transaction manager is
     * not configured for nested transactions, so the savepoint is taken on the transaction's own connection.
     */
    private UUID createInSavepoint(ImportHandler handler, ImportRow row) {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            Savepoint savepoint = connection.setSavepoint();
            try {
                UUID id = handler.create(row);
                connection.releaseSavepoint(savepoint);
                return id;
            } catch (RuntimeException e) {
                connection.rollback(savepoint);
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("Could not use a savepoint for an import row", e);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    private ImportRowStore.NewRow errorRow(ImportRow row, List<RowError> problems) {
        RowError first = problems.get(0);
        String message = String.join(" ", problems.stream().map(RowError::message).toList());
        return new ImportRowStore.NewRow(row.rowNumber(), RowStatus.ERROR, toJson(row.values()), first.field(),
                first.code(), truncate(message, 1000), toJson(problems.stream().map(p -> {
                    Map<String, String> m = new LinkedHashMap<>();
                    m.put("field", p.field());
                    m.put("code", p.code());
                    m.put("message", p.message());
                    return m;
                }).toList()));
    }

    private Map<String, String> values(String valuesJson) {
        return json.readValue(valuesJson, STRINGS);
    }

    private String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
