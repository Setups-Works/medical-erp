package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.domain.ImportTemplateJob;
import com.setupsworks.marunthagam.modules.tenancy.domain.ImportTemplateJob.RowError;
import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;
import com.setupsworks.marunthagam.modules.tenancy.domain.State;
import com.setupsworks.marunthagam.modules.tenancy.repository.ImportTemplateJobRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.LookupOptionRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.StateRepository;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.ColumnSpec;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportTemplateCatalog.TemplateSpec;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportWorkbookEngine.LookupEntry;
import com.setupsworks.marunthagam.modules.tenancy.service.ImportWorkbookEngine.ValidationOutcome;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Generates Excel import templates with hints, tooltips, defaults and locked dropdown master data,
 * validates uploaded workbooks by row number, and exports failed-rows-only workbooks (PLT-32).
 */
@Service
public class ImportTemplatesService {

    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024; // 5 MB

    public record ColumnView(
            String key,
            String label,
            boolean required,
            String type,
            String hint,
            String tooltip,
            String defaultValue,
            String listCode,
            List<LookupEntry> options) {
    }

    public record TemplateView(
            String code,
            String name,
            String description,
            String phase,
            String sheetName,
            String fileName,
            List<ColumnView> columns) {
    }

    public record TemplateSummary(
            String code,
            String name,
            String description,
            String phase,
            int columnCount,
            int requiredCount,
            int dropdownCount,
            String fileName) {
    }

    public record RecentJobView(
            UUID jobId,
            String templateCode,
            String fileName,
            int totalRows,
            int validRows,
            int failedRows,
            Instant createdAt) {
    }

    public record TemplatesOverview(
            List<TemplateView> templates,
            List<RecentJobView> recentJobs) {
    }

    public record ValidationResultView(
            UUID jobId,
            String templateCode,
            String fileName,
            int totalRows,
            int validRows,
            int failedRows,
            boolean failedRowsDownloadAvailable,
            List<RowError> errors) {
    }

    public record DownloadedWorkbook(String fileName, byte[] bytes) {
    }

    private final LookupOptionRepository lookupOptions;
    private final StateRepository states;
    private final ImportTemplateJobRepository jobs;
    private final Clock clock;
    private final AuditRecorder audit;

    ImportTemplatesService(LookupOptionRepository lookupOptions, StateRepository states,
            ImportTemplateJobRepository jobs, Clock clock, AuditRecorder audit) {
        this.audit = audit;
        this.lookupOptions = lookupOptions;
        this.states = states;
        this.jobs = jobs;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TemplatesOverview overview() {
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, List<LookupEntry>> lookups = loadLookups();
        List<TemplateView> templates = ImportTemplateCatalog.all().stream()
                .map(spec -> toView(spec, lookups))
                .toList();
        List<RecentJobView> recent = jobs.findTop20ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(j -> new RecentJobView(j.getId(), j.getTemplateCode(), j.getFileName(), j.getTotalRows(),
                        j.getValidRows(), j.getFailedRows(), j.getCreatedAt()))
                .toList();
        return new TemplatesOverview(templates, recent);
    }

    @Transactional(readOnly = true)
    public DownloadedWorkbook downloadTemplate(String code) {
        TemplateSpec spec = requireTemplate(code);
        Map<String, List<LookupEntry>> lookups = loadLookups();
        byte[] bytes = ImportWorkbookEngine.buildTemplate(spec, lookups);
        return new DownloadedWorkbook(fileNameFor(spec, false), bytes);
    }

    @Transactional
    public ValidationResultView validateUpload(String code, MultipartFile file) {
        TemplateSpec spec = requireTemplate(code);
        if (file == null || file.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                    "Choose an .xlsx Excel file to validate.");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_TOO_LARGE",
                    "Keep import workbooks under 5 MB.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception ex) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_IMPORT_FILE_INVALID",
                    "Could not read the uploaded file.");
        }

        Map<String, List<LookupEntry>> lookups = loadLookups();
        ValidationOutcome outcome = ImportWorkbookEngine.validateWorkbook(spec, lookups, bytes);

        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        String originalName = sanitizeFilename(file.getOriginalFilename(), fileNameFor(spec, false));

        ImportTemplateJob job = ImportTemplateJob.create(
                tenantId, userId, clock.instant(), spec.code(), originalName,
                outcome.totalRows(), outcome.validRows(), outcome.errors(), outcome.failedRows());
        jobs.save(job);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.IMPORT_TEMPLATE_JOB, job.getId(),
                "Checked " + originalName + " against the " + spec.code() + " template"));

        return new ValidationResultView(
                job.getId(),
                job.getTemplateCode(),
                job.getFileName(),
                job.getTotalRows(),
                job.getValidRows(),
                job.getFailedRows(),
                job.getFailedRows() > 0,
                job.getErrors());
    }

    @Transactional(readOnly = true)
    public DownloadedWorkbook downloadFailedRows(UUID jobId) {
        UUID tenantId = TenantContext.requireTenantId();
        ImportTemplateJob job = jobs.findByIdAndTenantId(jobId, tenantId)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_IMPORT_JOB_NOT_FOUND",
                        "Import validation job not found."));
        if (job.getFailedRowsData().isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_IMPORT_NO_FAILED_ROWS",
                    "Every row in this upload is valid — there are no failed rows to download.");
        }
        TemplateSpec spec = requireTemplate(job.getTemplateCode());
        Map<String, List<LookupEntry>> lookups = loadLookups();
        byte[] bytes = ImportWorkbookEngine.buildFailedRowsWorkbook(spec, lookups, job.getFailedRowsData());
        return new DownloadedWorkbook(fileNameFor(spec, true), bytes);
    }

    private Map<String, List<LookupEntry>> loadLookups() {
        Map<String, List<LookupEntry>> byCode = new LinkedHashMap<>();
        for (ReferenceData.LookupOption opt : lookupOptions.findByActiveTrueOrderByListCodeAscSortOrderAsc()) {
            byCode.computeIfAbsent(opt.getListCode(), k -> new ArrayList<>())
                    .add(new LookupEntry(opt.getCode(), opt.getLabel()));
        }
        List<LookupEntry> stateEntries = new ArrayList<>();
        for (State s : states.findAllByOrderBySortOrderAsc()) {
            stateEntries.add(new LookupEntry(s.getCode(), s.getCode() + " - " + s.getName()));
        }
        byCode.put(ImportTemplateCatalog.STATE_LIST_CODE, stateEntries);
        return byCode;
    }

    private TemplateView toView(TemplateSpec spec, Map<String, List<LookupEntry>> lookups) {
        List<ColumnView> cols = spec.columns().stream()
                .map(c -> columnView(c, lookups))
                .toList();
        return new TemplateView(spec.code(), spec.name(), spec.description(), spec.phase(), spec.sheetName(),
                fileNameFor(spec, false), cols);
    }

    private static ColumnView columnView(ColumnSpec c, Map<String, List<LookupEntry>> lookups) {
        List<LookupEntry> opts = c.listCode() == null ? List.of() : lookups.getOrDefault(c.listCode(), List.of());
        return new ColumnView(c.key(), c.label(), c.required(), c.type().name(), c.hint(), c.tooltip(),
                c.defaultValue(), c.listCode(), opts);
    }

    private static TemplateSpec requireTemplate(String code) {
        return ImportTemplateCatalog.find(code)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_IMPORT_TEMPLATE_UNKNOWN",
                        "Unknown import template."));
    }

    private static String fileNameFor(TemplateSpec spec, boolean failedOnly) {
        String base = "meno-" + spec.code().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        return failedOnly ? base + "-failed-rows.xlsx" : base + "-template.xlsx";
    }

    private static String sanitizeFilename(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String base = raw.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (base.isBlank()) {
            return fallback;
        }
        return base.length() > 200 ? base.substring(0, 200) : base;
    }
}
