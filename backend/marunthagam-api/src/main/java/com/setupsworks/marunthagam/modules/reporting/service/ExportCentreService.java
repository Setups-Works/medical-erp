package com.setupsworks.marunthagam.modules.reporting.service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ExportSource;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore;
import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore.DataClass;
import com.setupsworks.marunthagam.modules.reporting.repository.ExportStore.Job;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Export centre (/admin/exports; RPT-11, ADM-07, SEC-11). An export is a job: the person asks for a source (a report or a master, or everything they may see) in CSV, Excel or PDF, the job runs, and the file
 * is kept for the business's retention days so it can be downloaded again. The data's class (SEC-11) decides what happens: restricted data waits in the approval inbox (unless the person may export restricted
 * data themselves), every file carries a watermark (who, when, which job), and a bulk export tells the owner. Runs in the person's own request (the permissions are theirs and the source's own download rules apply:
 * same permission, row cap and audit entry); the job row and the file are the record. Scheduled emails are in {@link ExportScheduleService}.
 */
@Service
public class ExportCentreService {

    private static final Logger log = LoggerFactory.getLogger(ExportCentreService.class);

    static final String VIEW = "reporting.export.view";
    static final String RUN = "reporting.export.run";
    static final String MANAGE = "reporting.export.manage";
    static final String RESTRICTED = "reporting.export.restricted";
    static final String FULL = "reporting.export.full";
    static final String ALERT = "reporting.export.alert";
    static final String APPROVAL_TYPE = "EXPORT";
    static final String S_APPROVAL = "reporting.export_approval_enabled";
    static final String S_RETENTION = "reporting.export_retention_days";
    static final String S_BULK_ROWS = "reporting.export_bulk_rows";
    static final String S_BULK_HOUR = "reporting.export_bulk_per_hour";
    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final Set<String> FORMATS = Set.of("CSV", "XLSX", "PDF");
    private static final TypeReference<Map<String, String>> MAP = new TypeReference<>() { };

    @Schema(name = "ExportOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "ExportDataClass")
    public record ClassView(String code, String label, boolean approvalRequired) {
    }

    @Schema(name = "ExportSourceView")
    public record SourceView(String code, String label, String group, boolean master, List<String> params, String dataClass, boolean approvalNeeded, boolean allowed) {
    }

    @Schema(name = "ExportOptions")
    public record Options(List<SourceView> sources, List<Option> formats, List<Option> periods, List<Option> frequencies, List<ClassView> classes, boolean canFull, boolean canSchedule, boolean canManage, boolean emailReady) {
    }

    @Schema(name = "ExportFieldClass")
    public record FieldView(String sourceCode, String sourceLabel, String column, String dataClass, String dataClassLabel) {
    }

    @Schema(name = "ExportJob")
    public record JobView(String id, String kind, String sourceCode, String sourceLabel, String format, Map<String, String> filters, String status, String dataClass, String dataClassLabel, Long rowCount,
            String fileName, Long sizeBytes, String message, boolean bulk, Instant expiresAt, Instant createdAt, String createdBy, boolean mine, boolean canDownload, boolean canRun, boolean canCancel,
            String scheduleId, String approvalId, long version) {
    }

    @Schema(name = "ExportJobPage")
    public record JobPage(List<JobView> items, int page, int size, long totalItems, int totalPages) {
    }

    /** {@code id} is made by the client, so a repeated click or a retry returns the same job. {@code sourceCode} null is the full export. */
    @Schema(name = "CreateExportRequest")
    public record CreateRequest(UUID id, String sourceCode, String format, Map<String, String> filters) {
    }

    public record Download(String fileName, String contentType, byte[] bytes) {
    }

    private final ExportStore store;
    private final ExportSources sources;
    private final ExportCentreProperties properties;
    private final PermissionChecker permissions;
    private final SettingsFacade settings;
    private final ApprovalGate gate;
    private final FileStore files;
    private final AuditRecorder audit;
    private final InAppNotifier notifier;
    private final AlertRecipients recipients;
    private final com.setupsworks.marunthagam.modules.notification.api.EmailSender email;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;

    ExportCentreService(ExportStore store, ExportSources sources, ExportCentreProperties properties, PermissionChecker permissions, SettingsFacade settings, ApprovalGate gate, FileStore files, AuditRecorder audit,
            InAppNotifier notifier, AlertRecipients recipients, com.setupsworks.marunthagam.modules.notification.api.EmailSender email, JsonMapper json, Clock clock, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.sources = sources;
        this.properties = properties;
        this.permissions = permissions;
        this.settings = settings;
        this.gate = gate;
        this.files = files;
        this.audit = audit;
        this.notifier = notifier;
        this.recipients = recipients;
        this.email = email;
        this.json = json;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- reading

    public Options options() {
        permissions.require(VIEW);
        boolean approval = approvalSetting() && !permissions.has(RESTRICTED);
        List<ExportStore.FieldClass> fields = store.fieldClasses();
        Map<String, DataClass> classes = new LinkedHashMap<>();
        store.classes().forEach(c -> classes.put(c.code(), c));
        List<SourceView> views = new ArrayList<>();
        for (ExportSource s : sources.all()) {
            DataClass c = store.highestClass(List.of(s.code()));
            views.add(new SourceView(s.code(), s.label(), s.group(), s.master(), s.params(), c.code(), approval && c.approvalRequired(), permissions.has(s.permission())));
        }
        return new Options(views, List.of(new Option("CSV", "CSV"), new Option("XLSX", "Excel"), new Option("PDF", "PDF")),
                List.of(new Option("DAY", "Yesterday"), new Option("WEEK", "The last 7 days"), new Option("MONTH_TO_DATE", "This month so far"), new Option("PREVIOUS_MONTH", "The previous month")),
                List.of(new Option("DAILY", "Every day"), new Option("WEEKLY", "Every week"), new Option("MONTHLY", "Every month")),
                classes.values().stream().map(c -> new ClassView(c.code(), c.label(), c.approvalRequired())).toList(), permissions.has(FULL), permissions.has(ExportScheduleService.SCHEDULE), permissions.has(MANAGE), email.enabled());
    }

    public List<FieldView> fields() {
        permissions.require(VIEW);
        Map<String, DataClass> classes = new LinkedHashMap<>();
        store.classes().forEach(c -> classes.put(c.code(), c));
        List<FieldView> out = new ArrayList<>();
        for (var f : store.fieldClasses()) {
            var source = sources.find(f.sourceCode());
            if (source.isPresent()) {
                out.add(new FieldView(f.sourceCode(), source.get().label(), f.column(), f.dataClass(), classes.get(f.dataClass()).label()));
            }
        }
        return out;
    }

    public JobPage jobs(String status, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        if (status != null && !status.isBlank() && !Set.of("PENDING_APPROVAL", "APPROVED", "READY", "FAILED", "REJECTED", "CANCELLED").contains(status)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_STATUS_INVALID", "Choose a status from the list.").setProperty("field", "status");
        }
        var result = store.jobs(tenantId, permissions.has(MANAGE) ? null : me(), status == null || status.isBlank() ? null : status, pg * sz, sz);
        return new JobPage(result.rows().stream().map(this::view).toList(), pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz));
    }

    public JobView job(UUID id) {
        permissions.require(VIEW);
        return view(find(id));
    }

    // ---------------------------------------------------------------- creating and running

    public JobView create(CreateRequest request) {
        permissions.require(RUN);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        if (request == null || request.id() == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_ID_REQUIRED", "Reload the page and try again.");
        }
        var existing = store.findJob(tenantId, request.id());
        if (existing.isPresent()) {
            if (!existing.get().createdBy().equals(userId)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "EXPORT_ID_TAKEN", "Reload the page and try again.");
            }
            return view(existing.get());
        }
        String format = request.format() == null ? "" : request.format().trim().toUpperCase(java.util.Locale.ROOT);
        if (!FORMATS.contains(format)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_FORMAT_INVALID", "Choose CSV, Excel or PDF.").setProperty("field", "format");
        }
        boolean full = request.sourceCode() == null || request.sourceCode().isBlank();
        String kind;
        String source = null;
        Map<String, String> filters = Map.of();
        DataClass cls;
        if (full) {
            permissions.require(FULL);
            if (!format.equals("XLSX")) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_FORMAT_INVALID", "The full export is an Excel file.").setProperty("field", "format");
            }
            kind = "FULL";
            cls = store.highestClass(permittedSources().stream().map(ExportSource::code).toList());
        } else {
            ExportSource s = sources.find(request.sourceCode()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_SOURCE_UNKNOWN", "Choose what to export from the list.").setProperty("field", "sourceCode"));
            permissions.require(s.permission());
            filters = checkedFilters(s, request.filters());
            kind = s.master() ? "MASTER" : "REPORT";
            source = s.code();
            cls = store.highestClass(List.of(s.code()));
        }
        boolean approval = approvalSetting() && cls.approvalRequired() && !permissions.has(RESTRICTED);
        Instant now = clock.instant();
        String filtersJson = json.writeValueAsString(filters);
        String label = full ? "everything" : sources.find(source).orElseThrow().label();
        String finalSource = source;
        String finalKind = kind;
        Job job = tx.execute(status -> {
            store.insertJob(tenantId, request.id(), finalKind, finalSource, format, filtersJson, approval ? "PENDING_APPROVAL" : "APPROVED", cls.code(), null, userId, now);
            if (approval) {
                // Before the first audit entry of this transaction: the request is made in its own transaction (the audit chain is one line).
                ApprovalGate.Result r = gate.request(APPROVAL_TYPE, request.id(), shortId(request.id()), null, BigDecimal.ZERO, "Export of " + label + " (" + cls.label() + ")", userId);
                store.setApproval(tenantId, request.id(), r.requestId(), now);
            }
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.EXPORT_JOB, request.id(), (approval ? "Asked to export " : "Started an export of ") + label + " as " + format)
                    .after(Map.of("class", cls.code(), "format", format)));
            return store.findJob(tenantId, request.id()).orElseThrow();
        });
        return approval ? view(job) : view(execute(job));
    }

    /** The person whose request it was runs it once it is approved. */
    public JobView run(UUID id) {
        permissions.require(RUN);
        Job job = find(id);
        if (!job.createdBy().equals(me())) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "Only the person who asked can run this export.");
        }
        if (!job.status().equals("APPROVED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EXPORT_NOT_RUNNABLE", "This export is not waiting to run.");
        }
        return view(execute(job));
    }

    public JobView cancel(UUID id) {
        permissions.require(VIEW);
        Job job = find(id);
        if (!job.createdBy().equals(me()) && !permissions.has(MANAGE)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        boolean ok = Boolean.TRUE.equals(tx.execute(status -> {
            boolean moved = store.setStatus(tenantId, id, List.of("PENDING_APPROVAL", "APPROVED"), "CANCELLED", null, clock.instant(), me());
            if (moved) {
                gate.resolve(APPROVAL_TYPE, id, "CANCELLED", me(), null);
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EXPORT_JOB, id, "Cancelled an export"));
            }
            return moved;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EXPORT_NOT_CANCELLABLE", "This export can no longer be cancelled.");
        }
        return view(find(id));
    }

    public Download download(UUID id) {
        permissions.require(VIEW);
        Job job = find(id);
        if (!job.createdBy().equals(me()) && !permissions.has(MANAGE)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "EXPORT_NOT_FOUND", "We couldn’t find that export.");
        }
        if (!job.status().equals("READY") || job.fileId() == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EXPORT_NOT_READY", "This export has no file to download.");
        }
        if (job.expiresAt() != null && job.expiresAt().isBefore(clock.instant())) {
            throw new MarunthagamException(HttpStatus.GONE, "EXPORT_EXPIRED", "This file is no longer kept. Run the export again.");
        }
        StoredFileContent file = files.get(job.fileId()).orElseThrow(() -> new MarunthagamException(HttpStatus.GONE, "EXPORT_EXPIRED", "This file is no longer kept. Run the export again."));
        tx.executeWithoutResult(status -> audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.EXPORT_JOB, id, "Downloaded the file of an export (" + job.fileName() + ")")));
        return new Download(job.fileName(), file.info().kind().contentType(), file.bytes());
    }

    /** Called by the approval inbox in the deciding transaction. */
    void decided(UUID id, String status) {
        UUID tenantId = TenantContext.requireTenantId();
        store.setStatus(tenantId, id, List.of("PENDING_APPROVAL"), status, status.equals("REJECTED") ? "The approver refused this export." : null, clock.instant(), TenantContext.userId().orElse(null));
    }

    /**
     * Makes the file of a job as the signed-in person (also used by the scheduler, as the schedule's owner): runs the source, converts, watermarks, keeps the file, and tells the owner when it is a bulk export.
     * A failure the person can act on (too many rows, too big) is the job's FAILED message, not an error.
     */
    Job execute(Job job) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        Instant now = clock.instant();
        String name = store.userName(tenantId, userId).orElse("Unknown");
        DataClass cls = store.classes().stream().filter(c -> c.code().equals(job.dataClass())).findFirst().orElseThrow();
        String watermark = "Exported by " + name + " on " + STAMP.format(now.atZone(INDIA)) + " IST, export " + shortId(job.id()) + ", class: " + cls.label();
        try {
            Map<String, String> filters = json.readValue(job.filters(), MAP);
            Map<String, List<List<String>>> sheets = new LinkedHashMap<>();
            long rows = 0;
            if (job.sourceCode() == null) {
                for (ExportSource s : permittedSources()) {
                    try {
                        List<List<String>> table = ExportFormats.parse(csvOf(s, new ExportSource.Params(Map.of())));
                        sheets.put(s.label(), table);
                        rows += Math.max(0, table.size() - 1);
                    } catch (MarunthagamException e) {
                        sheets.put(s.label(), List.of(List.of("Not included"), List.of(e.getMessage())));
                    }
                }
            } else {
                ExportSource s = sources.find(job.sourceCode()).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EXPORT_SOURCE_UNKNOWN", "This export is no longer available."));
                List<List<String>> table = ExportFormats.parse(csvOf(s, new ExportSource.Params(filters)));
                rows = Math.max(0, table.size() - 1);
                sheets.put(s.label(), table);
            }
            String base = job.sourceCode() == null ? "meno-everything" : job.sourceCode();
            byte[] bytes;
            FileKind kind;
            String ext;
            switch (job.format()) {
                case "XLSX" -> {
                    bytes = ExportFormats.xlsx(sheets, watermark, name);
                    kind = FileKind.XLSX;
                    ext = ".xlsx";
                }
                case "PDF" -> {
                    if (rows > properties.maxPdfRows()) {
                        throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EXPORT_PDF_TOO_LARGE", "A PDF holds at most " + properties.maxPdfRows() + " rows (this one has " + rows + "). Narrow the filters or choose Excel.");
                    }
                    var only = sheets.entrySet().iterator().next();
                    bytes = ExportFormats.pdf(only.getKey(), only.getValue(), watermark);
                    kind = FileKind.PDF;
                    ext = ".pdf";
                }
                default -> {
                    byte[] raw = csvBytes(sheets.values().iterator().next());
                    bytes = ExportFormats.csv(raw, watermark);
                    kind = FileKind.CSV;
                    ext = ".csv";
                }
            }
            String fileName = base + "-" + FILE_STAMP.format(now.atZone(INDIA)) + ext;
            long finalRows = rows;
            boolean bulk = rows >= settings.number(S_BULK_ROWS) || store.readyJobsSince(tenantId, userId, now.minus(Duration.ofHours(1))) + 1 >= settings.number(S_BULK_HOUR);
            byte[] finalBytes = bytes;
            FileKind finalKind = kind;
            tx.executeWithoutResult(status -> {
                StoredFileInfo file = files.put("EXPORT", fileName, finalBytes, Set.of(finalKind), properties.maxFileBytes());
                store.setReady(tenantId, job.id(), file.id(), fileName, finalBytes.length, finalRows, bulk, now.plus(Duration.ofDays(settings.number(S_RETENTION))), now, userId);
                audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.EXPORT_JOB, job.id(), "Export ready: " + fileName + " (" + finalRows + " rows" + (bulk ? ", bulk export" : "") + ")")
                        .after(Map.of("rows", finalRows, "class", cls.code(), "format", job.format(), "bulk", bulk)));
                if (bulk) {
                    tellOwners(name, fileName, finalRows);
                }
            });
        } catch (MarunthagamException e) {
            fail(tenantId, job.id(), userMessage(e), userId);
        } catch (RuntimeException e) {
            log.error("export {} failed for tenant {}", job.id(), tenantId, e);
            fail(tenantId, job.id(), "We couldn’t create the file. Try again.", userId);
        }
        return store.findJob(tenantId, job.id()).orElseThrow();
    }

    private static String userMessage(MarunthagamException e) {
        return switch (e.code()) {
            case "FILES_TOO_LARGE" -> "The file is too big to keep. Narrow the filters or choose CSV.";
            case "COMMON_PERMISSION_DENIED" -> "You no longer have permission for this export.";
            default -> e.getMessage().length() > 300 ? e.getMessage().substring(0, 300) : e.getMessage();
        };
    }

    private void fail(UUID tenantId, UUID id, String message, UUID by) {
        tx.executeWithoutResult(status -> {
            store.setStatus(tenantId, id, List.of("PENDING_APPROVAL", "APPROVED"), "FAILED", message, clock.instant(), by);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EXPORT_JOB, id, "An export could not be created: " + message));
        });
    }

    private void tellOwners(String name, String fileName, long rows) {
        String title = "Large export by " + name;
        String body = fileName + " has " + rows + " rows, or the person has run many exports within the hour.";
        for (UUID owner : recipients.holdersOf(TenantContext.requireTenantId(), ALERT)) {
            notifier.notify(owner, new InAppNotifier.Notice("BULK_EXPORT", InAppNotifier.Severity.WARNING, title.length() > 120 ? title.substring(0, 120) : title, body, "/admin/exports"));
        }
    }

    // ---------------------------------------------------------------- helpers

    List<ExportSource> permittedSources() {
        return sources.all().stream().filter(s -> permissions.has(s.permission())).toList();
    }

    /** The source's CSV as bytes (its own download, written to memory: rows are capped by the report's own limit and the file by the store's). */
    byte[] csvOf(ExportSource s, ExportSource.Params params) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        s.run(params, (filename, contentType) -> out);
        return out.toByteArray();
    }

    private static byte[] csvBytes(List<List<String>> table) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream(); var csv = new com.setupsworks.marunthagam.common.export.ReportCsv(out, table.get(0))) {
            for (int i = 1; i < table.size(); i++) {
                csv.row(table.get(i));
            }
            csv.close();
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private Map<String, String> checkedFilters(ExportSource s, Map<String, String> given) {
        Map<String, String> out = new LinkedHashMap<>();
        if (given != null) {
            for (var e : given.entrySet()) {
                if (e.getValue() == null || e.getValue().isBlank()) {
                    continue;
                }
                if (!s.params().contains(e.getKey())) {
                    throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_PARAM_INVALID", "This export does not take that filter.").setProperty("field", e.getKey());
                }
                if (e.getValue().length() > 100) {
                    throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_PARAM_INVALID", "That is too long.").setProperty("field", e.getKey());
                }
                if (e.getKey().equals("q") && e.getValue().trim().length() < 2) {
                    throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EXPORT_PARAM_INVALID", "Type at least 2 letters to search.").setProperty("field", "q");
                }
                out.put(e.getKey(), e.getValue().trim());
            }
        }
        ExportSource.Params p = new ExportSource.Params(out);
        LocalDate from = p.date("from");
        LocalDate to = p.date("to");
        p.date("asOf");
        p.uuid("branchId");
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID", "The From date must be on or before the To date.").setProperty("field", "from");
        }
        return out;
    }

    private boolean approvalSetting() {
        return settings.flag(S_APPROVAL);
    }

    private UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED, "COMMON_UNAUTHENTICATED", "Sign in to continue."));
    }

    private Job find(UUID id) {
        return store.findJob(TenantContext.requireTenantId(), id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "EXPORT_NOT_FOUND", "We couldn’t find that export."));
    }

    static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    JobView view(Job j) {
        boolean mine = j.createdBy().equals(me());
        boolean expired = j.status().equals("READY") && j.expiresAt() != null && j.expiresAt().isBefore(clock.instant());
        String status = expired ? "EXPIRED" : j.status();
        Map<String, String> filters;
        try {
            filters = json.readValue(j.filters(), MAP);
        } catch (RuntimeException e) {
            filters = Map.of();
        }
        String sourceLabel = j.sourceCode() == null ? "Everything" : sources.find(j.sourceCode()).map(ExportSource::label).orElse(j.sourceCode());
        String className = store.classes().stream().filter(c -> c.code().equals(j.dataClass())).map(DataClass::label).findFirst().orElse(j.dataClass());
        boolean owner = mine || permissions.has(MANAGE);
        return new JobView(j.id().toString(), j.kind(), j.sourceCode(), sourceLabel, j.format(), filters, status, j.dataClass(), className, j.rowCount(), j.fileName(), j.sizeBytes(), j.message(), j.bulk(),
                j.expiresAt(), j.createdAt(), j.createdByName(), mine, owner && status.equals("READY"), mine && status.equals("APPROVED"), owner && (status.equals("PENDING_APPROVAL") || status.equals("APPROVED")),
                j.scheduleId() == null ? null : j.scheduleId().toString(), j.approvalId() == null ? null : j.approvalId().toString(), j.version());
    }
}
