package com.setupsworks.marunthagam.modules.imports.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;
import com.setupsworks.marunthagam.modules.imports.domain.ColumnMapping;
import com.setupsworks.marunthagam.modules.imports.repository.ImportSourceStore;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.modules.imports.domain.ErrorCsv;
import com.setupsworks.marunthagam.modules.imports.domain.ImportStatus;
import com.setupsworks.marunthagam.modules.imports.domain.RowStatus;
import com.setupsworks.marunthagam.modules.imports.domain.TabularReader;
import com.setupsworks.marunthagam.modules.imports.repository.ImportJobStore;
import com.setupsworks.marunthagam.modules.imports.repository.ImportJobStore.Job;
import com.setupsworks.marunthagam.modules.imports.repository.ImportRowStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Import centre's use cases (PLT-16, ADM-06): the types on offer, a template, upload, the job list, one job with its
 * rows, the error file, approve, re-run and discard. Viewing needs {@code imports.job.view}; changing anything needs
 * {@code imports.job.manage} <em>and</em> the type's own permission (the handler says which). The checking and the
 * creating run later on a worker ({@link ImportWorker}); this class only moves the job along and records who did it.
 * Another tenant's job is 404 IMPORTS_JOB_NOT_FOUND.
 */
@Service
public class ImportJobService {

    public static final String VIEW = "imports.job.view";
    public static final String MANAGE = "imports.job.manage";
    /** The business setting that switches on files from other software (PLT-26). */
    static final String SOURCES_SETTING = "imports.sources_enabled";
    /** What an import file may be (found from the bytes, not the name). */
    private static final EnumSet<FileKind> ACCEPTED = EnumSet.of(FileKind.CSV, FileKind.XLSX);
    private static final TypeReference<List<ImportNewMaster>> NEW_MASTERS = new TypeReference<>() { };
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() { };
    private static final TypeReference<List<Map<String, String>>> ERRORS = new TypeReference<>() { };
    private static final TypeReference<Map<String, String>> VALUES = new TypeReference<>() { };

    private final ImportHandlers handlers;
    private final ImportJobStore jobs;
    private final ImportSourceStore sources;
    private final SettingsFacade settings;
    private final ImportRowStore rows;
    private final ImportDispatcher dispatcher;
    private final ImportProperties properties;
    private final FileStore files;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    ImportJobService(ImportHandlers handlers, ImportJobStore jobs, ImportSourceStore sources, SettingsFacade settings,
            ImportRowStore rows, ImportDispatcher dispatcher, ImportProperties properties, FileStore files, PermissionChecker permissions, AuditRecorder audit,
            JsonMapper json, Clock clock) {
        this.handlers = handlers;
        this.jobs = jobs;
        this.sources = sources;
        this.settings = settings;
        this.rows = rows;
        this.dispatcher = dispatcher;
        this.properties = properties;
        this.files = files;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ views

    /** An import type: its columns and limits. {@code allowed}: whether the signed-in person may upload it. */
    public record ImportTypeView(
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ImportColumn> columns,
            @Schema(requiredMode = RequiredMode.REQUIRED) long maxFileBytes,
            @Schema(requiredMode = RequiredMode.REQUIRED) int maxRows,
            @Schema(requiredMode = RequiredMode.REQUIRED) String permission,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean allowed,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean canCreateMasters) {
    }

    /**
     * A job. {@code message} is set for FAILED; {@code rerunOf} when this job re-runs another; {@code startedAt} /
     * {@code finishedAt} while it hasn't started / finished are absent. {@code version} is also the ETag.
     */
    public record ImportJobView(
            @Schema(requiredMode = RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String typeLabel,
            @Schema(requiredMode = RequiredMode.REQUIRED, allowableValues = { "UPLOADED", "VALIDATING", "VALIDATED",
                    "COMMITTING", "COMPLETED", "FAILED", "DISCARDED" }) String status,
            @Schema(requiredMode = RequiredMode.REQUIRED) String originalName,
            @Schema(requiredMode = RequiredMode.REQUIRED) int totalRows,
            @Schema(requiredMode = RequiredMode.REQUIRED) int validRows,
            @Schema(requiredMode = RequiredMode.REQUIRED) int errorRows,
            @Schema(requiredMode = RequiredMode.REQUIRED) int createdRows,
            @Schema(nullable = true) UUID rerunOf,
            @Schema(nullable = true) Instant startedAt,
            @Schema(nullable = true) Instant finishedAt,
            @Schema(nullable = true) String message,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> warnings,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant createdAt,
            @Schema(nullable = true) UUID createdBy,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant updatedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean createMissing,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ImportNewMaster> newMasters,
            @Schema(nullable = true, description = "The software the file came from (PLT-26), when it is not our template") String source) {
    }

    /** A program whose exported column names are understood (PLT-26). */
    public record ImportSourceView(
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) String label) {
    }

    /** {@code enabled} is the business's setting; {@code items} is empty while it is off. */
    public record ImportSourcesView(
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean enabled,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ImportSourceView> items) {
    }

    /** A master the approval will create (or did), and how many rows asked for it (CAT-29). */
    public record ImportNewMaster(
            @Schema(requiredMode = RequiredMode.REQUIRED) String kind,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) int rows) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record ImportJobPage(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ImportJobView> items,
            @Schema(requiredMode = RequiredMode.REQUIRED) int page,
            @Schema(requiredMode = RequiredMode.REQUIRED) int size,
            @Schema(requiredMode = RequiredMode.REQUIRED) long totalItems,
            @Schema(requiredMode = RequiredMode.REQUIRED) int totalPages) {
    }

    /** One problem of a row. */
    public record ImportRowError(
            @Schema(nullable = true) String field,
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) String message) {
    }

    /**
     * One row of the file. {@code values} are the cells by column key; {@code field}, {@code code} and
     * {@code message} describe the first problem and {@code errors} lists all of them (ERROR rows only).
     * {@code entityId} is the record a CREATED row made.
     */
    public record ImportRowView(
            @Schema(requiredMode = RequiredMode.REQUIRED) int rowNumber,
            @Schema(requiredMode = RequiredMode.REQUIRED, allowableValues = { "VALID", "ERROR", "CREATED" }) String status,
            @Schema(requiredMode = RequiredMode.REQUIRED) Map<String, String> values,
            @Schema(nullable = true) String field,
            @Schema(nullable = true) String code,
            @Schema(nullable = true) String message,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ImportRowError> errors,
            @Schema(nullable = true) UUID entityId) {
    }

    public record ImportRowPage(
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ImportRowView> items,
            @Schema(requiredMode = RequiredMode.REQUIRED) int page,
            @Schema(requiredMode = RequiredMode.REQUIRED) int size,
            @Schema(requiredMode = RequiredMode.REQUIRED) long totalItems,
            @Schema(requiredMode = RequiredMode.REQUIRED) int totalPages) {
    }

    /** A file to download. */
    public record Download(String fileName, byte[] bytes) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public List<ImportTypeView> types() {
        permissions.require(VIEW);
        return handlers.all().stream().filter(this::switchedOn).map(h -> new ImportTypeView(h.type(), h.label(), h.columns(),
                properties.maxFileBytes(), properties.maxRows(), h.permission(), permissions.has(h.permission()),
                h.canCreateMasters())).toList();
    }

    /** A CSV with the header (the columns' labels) and one example row, so a person sees what each column takes. */
    @Transactional(readOnly = true)
    public Download template(String type) {
        permissions.require(VIEW);
        ImportHandler handler = usableHandler(type);
        List<ImportColumn> columns = handler.columns();
        StringBuilder out = new StringBuilder();
        out.append(csvLine(columns.stream().map(ImportColumn::label).toList()));
        out.append(csvLine(columns.stream().map(c -> c.example() == null ? "" : c.example()).toList()));
        return new Download(handler.type() + "-import-template.csv", out.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Transactional(readOnly = true)
    public ImportJobPage list(String type, ImportStatus status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        long offset = (long) page * size;
        ImportJobStore.Page found = jobs.page(tenantId, type, status, (int) Math.min(offset, Integer.MAX_VALUE), size);
        return new ImportJobPage(found.rows().stream().map(this::view).toList(), page, size, found.total(),
                (int) ((found.total() + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public ImportJobView get(UUID id) {
        permissions.require(VIEW);
        return view(find(id, false));
    }

    @Transactional(readOnly = true)
    public ImportRowPage rows(UUID id, RowStatus status, int page, int size) {
        permissions.require(VIEW);
        Job job = find(id, false);
        long offset = (long) page * size;
        ImportRowStore.Page found = rows.page(TenantContext.requireTenantId(), job.id(), status,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        return new ImportRowPage(found.rows().stream().map(this::rowView).toList(), page, size, found.total(),
                (int) ((found.total() + size - 1) / size));
    }

    /** The error rows with their original columns plus an {@code error} column (formula-safe, see {@link ErrorCsv}). */
    @Transactional(readOnly = true)
    public Download errors(UUID id) {
        permissions.require(VIEW);
        Job job = find(id, false);
        ImportHandler handler = handler(job.type());
        List<ImportColumn> columns = handler.columns();
        List<ErrorCsv.Line> lines = rows.all(TenantContext.requireTenantId(), id, RowStatus.ERROR).stream()
                .map(r -> new ErrorCsv.Line(json.readValue(r.valuesJson(), VALUES), r.errorMessage())).toList();
        String csv = ErrorCsv.build(columns.stream().map(ImportColumn::key).toList(),
                columns.stream().map(ImportColumn::label).toList(), lines);
        // A leading byte order mark makes Excel read the file as UTF-8 (names in other scripts stay readable).
        return new Download(job.type() + "-import-errors.csv", ("\uFEFF" + csv).getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ changes

    /**
     * Stores the file, reads its header and counts its rows (so a wrong file or too many rows is refused right away,
     * 400, with nothing kept) and creates the job; the rows are checked afterwards on a worker.
     */
    @Transactional
    public ImportJobView upload(String type, String fileName, InputStream content, boolean createMissing,
            String source) {
        permissions.require(MANAGE);
        ImportHandler handler = handlers.find(type).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "IMPORTS_TYPE_UNKNOWN", "We can't import this kind of data."));
        requireSwitchedOn(handler);
        permissions.require(handler.permission());
        String from = requireSource(source);
        dispatcher.requireCapacity();
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);

        // At most one byte more than the limit is read, so a huge upload is never held in memory.
        byte[] bytes;
        try {
            bytes = content.readNBytes((int) Math.min(properties.maxFileBytes(), Integer.MAX_VALUE - 1) + 1);
        } catch (IOException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_FILE_UNREADABLE",
                    "We couldn't read this file. Please upload it again.");
        }
        StoredFileInfo file = files.put("IMPORT", fileName, bytes, ACCEPTED, properties.maxFileBytes());
        // Structure only (header, columns, row count). The row rules run on the worker.
        TabularReader.Table table = TabularReader.read(bytes, file.kind(), properties.maxRows());
        ColumnMapping.of(handler.columns(), table.header(), from == null ? Map.of() : sources.aliases(from, type));
        if (table.rows().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_FILE_EMPTY",
                    "This file has a header but no data rows.");
        }
        return start(tenantId, userId, handler, file.id(), file.originalName(), null,
                createMissing && handler.canCreateMasters(), from);
    }

    /** The software a file may come from, and whether this business has the feature on (PLT-26). */
    @Transactional(readOnly = true)
    public ImportSourcesView sources() {
        permissions.require(VIEW);
        boolean on = settings.flag(SOURCES_SETTING);
        return new ImportSourcesView(on, on ? sources.all().stream().map(s -> new ImportSourceView(s.code(), s.label()))
                .toList() : List.of());
    }

    /** {@code null} for our own template; otherwise a known source, and only while the business setting is on. */
    private String requireSource(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        if (!settings.flag(SOURCES_SETTING)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_SOURCE_OFF",
                    "Importing files from other software is not switched on for this business.");
        }
        if (!sources.exists(source)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_SOURCE_UNKNOWN",
                    "We can't read files from this software.");
        }
        return source;
    }

    /** A new job from the stored file of {@code id}, checked again (use after fixing what the errors pointed at). */
    @Transactional
    public ImportJobView rerun(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Job old = find(id, true);
        ImportHandler handler = handler(old.type());
        requireSwitchedOn(handler);
        permissions.require(handler.permission());
        if (!old.status().canRerun()) {
            throw stateConflict(old.status(), "run it again");
        }
        dispatcher.requireCapacity();
        return start(tenantId, TenantContext.userId().orElse(null), handler, old.fileId(), old.originalName(), old.id(),
                old.createMissing(), old.source());
    }

    /**
     * Creates the valid rows (on a worker, in one transaction). The version must be the one the screen showed
     * (If-Match). Approving a job that is already COMMITTING or COMPLETED just returns it, so a double click or a
     * retry never creates anything twice.
     */
    @Transactional
    public ImportJobView approve(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Job job = find(id, true);
        permissions.require(handler(job.type()).permission());
        if (job.status() == ImportStatus.COMPLETED || job.status() == ImportStatus.COMMITTING) {
            return view(job);
        }
        if (job.status() != ImportStatus.VALIDATED) {
            throw stateConflict(job.status(), "approve it");
        }
        requireVersion(job, version);
        if (job.validRows() == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "IMPORTS_NO_VALID_ROWS",
                    "There are no valid rows to import. Fix the errors and upload the file again.");
        }
        jobs.transition(tenantId, id, ImportStatus.VALIDATED, ImportStatus.COMMITTING, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.IMPORT_JOB, id,
                "Approved import of " + job.validRows() + " rows from " + job.originalName())
                .after(Map.of("status", ImportStatus.COMMITTING.name(), "validRows", job.validRows(),
                        "errorRows", job.errorRows())));
        dispatcher.commitAfterCommit(tenantId, userId, id);
        return view(find(id, false));
    }

    /** Gives the job up before it completes (UPLOADED, VALIDATED or FAILED). Discarding a discarded job is a no-op. */
    @Transactional
    public ImportJobView discard(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Job job = find(id, true);
        permissions.require(handler(job.type()).permission());
        if (job.status() == ImportStatus.DISCARDED) {
            return view(job);
        }
        if (!job.status().canDiscard()) {
            throw stateConflict(job.status(), "discard it");
        }
        requireVersion(job, version);
        jobs.markDiscarded(tenantId, id, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.DISCARD, AuditEntity.IMPORT_JOB, id,
                "Discarded import of " + job.originalName()).after(Map.of("status", ImportStatus.DISCARDED.name())));
        return view(find(id, false));
    }

    // ------------------------------------------------------------------ helpers

    private ImportJobView start(UUID tenantId, UUID userId, ImportHandler handler, UUID fileId, String fileName,
            UUID rerunOf, boolean createMissing, String source) {
        UUID id = Uuids.v7();
        jobs.insert(tenantId, id, handler.type(), fileId, fileName, rerunOf, createMissing, source, userId,
                clock.instant());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("type", handler.type());
        after.put("file", fileName);
        after.put("status", ImportStatus.UPLOADED.name());
        if (source != null) {
            after.put("source", source);
        }
        if (rerunOf != null) {
            after.put("rerunOf", rerunOf.toString());
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.IMPORT_JOB, id,
                (rerunOf == null ? "Uploaded " : "Re-ran ") + handler.label().toLowerCase(java.util.Locale.ROOT)
                        + " import " + fileName).after(after));
        dispatcher.validateAfterCommit(tenantId, userId, id);
        return view(find(id, false));
    }

    private Job find(UUID id, boolean forUpdate) {
        return jobs.find(TenantContext.requireTenantId(), id, forUpdate).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "IMPORTS_JOB_NOT_FOUND", "This import doesn't exist."));
    }

    private boolean switchedOn(ImportHandler h) {
        return h.requiredSetting() == null || settings.flag(h.requiredSetting());
    }

    private void requireSwitchedOn(ImportHandler h) {
        if (!switchedOn(h)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IMPORTS_TYPE_OFF",
                    "This kind of import is not switched on for this business. Turn it on in Settings first.");
        }
    }

    private ImportHandler usableHandler(String type) {
        ImportHandler h = handler(type);
        requireSwitchedOn(h);
        return h;
    }

    private ImportHandler handler(String type) {
        return handlers.find(type).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "IMPORTS_TYPE_UNKNOWN",
                "We can't import this kind of data."));
    }

    private static void requireVersion(Job job, long version) {
        if (job.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "This import changed just now. Reload to see the latest and try again.");
        }
    }

    private static MarunthagamException stateConflict(ImportStatus status, String wanted) {
        return new MarunthagamException(HttpStatus.CONFLICT, "IMPORTS_STATE_CONFLICT",
                "This import is " + status.name().toLowerCase(java.util.Locale.ROOT) + ", so you can't " + wanted
                        + " now.").setProperty("jobStatus", status.name());
    }

    private ImportJobView view(Job j) {
        String label = handlers.find(j.type()).map(ImportHandler::label).orElse(j.type());
        return new ImportJobView(j.id(), j.type(), label, j.status().name(), j.originalName(), j.totalRows(),
                j.validRows(), j.errorRows(), j.createdRows(), j.rerunOf(), j.startedAt(), j.finishedAt(), j.message(),
                json.readValue(j.warningsJson(), STRINGS), j.createdAt(), j.createdBy(), j.updatedAt(), j.version(),
                j.createMissing(), json.readValue(j.newMastersJson(), NEW_MASTERS), j.source());
    }

    private ImportRowView rowView(ImportRowStore.Row r) {
        List<ImportRowError> errors = new ArrayList<>();
        for (Map<String, String> e : json.readValue(r.errorsJson(), ERRORS)) {
            errors.add(new ImportRowError(e.get("field"), e.get("code"), e.get("message")));
        }
        return new ImportRowView(r.rowNumber(), r.status().name(), json.readValue(r.valuesJson(), VALUES), r.field(),
                r.errorCode(), r.errorMessage(), errors, r.entityId());
    }

    /** One CSV line for the template (labels and examples are fixed text; no formula characters in them). */
    private static String csvLine(List<String> cells) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                line.append(',');
            }
            String cell = cells.get(i);
            boolean quote = cell.contains(",") || cell.contains("\"") || cell.contains("\n");
            line.append(quote ? "\"" + cell.replace("\"", "\"\"") + "\"" : cell);
        }
        return line.append("\r\n").toString();
    }
}
