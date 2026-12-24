package com.setupsworks.marunthagam.modules.audit.web;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.service.ActivityModule;
import com.setupsworks.marunthagam.modules.audit.service.AuditChainService;
import com.setupsworks.marunthagam.modules.audit.service.AuditExportService;
import com.setupsworks.marunthagam.modules.audit.service.AuditExportService.AuditExportFile;
import com.setupsworks.marunthagam.modules.audit.service.AuditExportService.Format;
import com.setupsworks.marunthagam.modules.audit.service.AuditReportService;
import com.setupsworks.marunthagam.modules.audit.service.AuditReportService.AuditEntryPage;
import com.setupsworks.marunthagam.modules.audit.service.AuditReportService.AuditOptions;
import com.setupsworks.marunthagam.modules.audit.service.AuditReportService.Query;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Audit report and Audit logs (/reports/audit, /admin/audit, PLT-12). Read-only: the trail is insert-only and has no write endpoints (audit rule
 * 1). Needs {@code audit.log.view} (checked in the service); tenant from the token only.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/audit-events", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Audit", description = "Who changed what and when: the append-only audit trail.")
class AuditController {

    private final AuditReportService service;
    private final AuditExportService exports;
    private final AuditChainService chain;

    AuditController(AuditReportService service, AuditExportService exports, AuditChainService chain) {
        this.service = service;
        this.exports = exports;
        this.chain = chain;
    }

    @Operation(summary = "Download the audit log as CSV or JSON (ADM-18)",
            description = "Same filters as the list (not the area), oldest first, with each entry's chain number and hash. "
                    + "At most meno.audit.export.max-rows entries; X-Meno-Export-Truncated says when a narrower period is needed. "
                    + "The download is itself audited.")
    @ApiResponse(responseCode = "200", description = "The file")
    @ApiResponse(responseCode = "400", description = "AUDIT_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping(path = "/export", produces = {"text/csv", MediaType.APPLICATION_JSON_VALUE})
    ResponseEntity<byte[]> exportAuditEvents(@RequestParam(defaultValue = "CSV") Format format,
            @RequestParam(required = false) UUID userId, @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) AuditEntity entityType,
            @RequestParam(required = false) @Size(max = 100) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        String id = entityId == null || entityId.isBlank() ? null : entityId.trim();
        AuditExportFile file = exports.export(format, new AuditExportService.Query(userId, action, entityType, id, from, to));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, file.contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.filename()).build().toString())
                .header("X-Meno-Export-Truncated", Boolean.toString(file.truncated()))
                .header("X-Meno-Export-Total", Long.toString(file.total()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(file.body());
    }

    @Operation(summary = "Is the audit log intact? What the nightly check and the signed anchors say (SEC-01)")
    @ApiResponse(responseCode = "200", description = "Size of the chain, anchors, the nightly check's latest answer")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/integrity")
    AuditChainService.AuditIntegrityStatus auditIntegrity() {
        return chain.status();
    }

    @Operation(summary = "Verify the audit log now (SEC-01 \"Verify records\")",
            description = "Recomputes every link of the chain and compares the signed anchors. Read-only.")
    @ApiResponse(responseCode = "200", description = "ok, or the first entry that does not fit")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping("/integrity/verify")
    AuditChainService.AuditIntegrity verifyAuditIntegrity() {
        return chain.verifyNow();
    }

    @Operation(summary = "Filter lists: the tenant's people, kinds of record and actions")
    @ApiResponse(responseCode = "200", description = "People (deactivated too), kinds of record and actions")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    AuditOptions auditOptions() {
        return service.options();
    }

    @Operation(summary = "Audit entries, newest first (page envelope)",
            description = "Filter by person, area of the product (module), kind of record, one record (entityType + entityId), action and period "
                    + "(from inclusive, to exclusive, ISO-8601 instants). Before / after values come masked.")
    @ApiResponse(responseCode = "200", description = "One page of entries")
    @ApiResponse(responseCode = "400", description = "AUDIT_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    AuditEntryPage listAuditEvents(@RequestParam(required = false) UUID userId,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) AuditEntity entityType,
            @RequestParam(required = false) ActivityModule module,
            @RequestParam(required = false) @Size(max = 100) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        String id = entityId == null || entityId.isBlank() ? null : entityId.trim();
        return service.search(new Query(userId, action, entityType, id, from, to, module, page, size));
    }
}
