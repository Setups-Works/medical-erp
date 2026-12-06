package com.setupsworks.meno.modules.audit.web;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.service.ActivityModule;
import com.setupsworks.meno.modules.audit.service.AuditReportService;
import com.setupsworks.meno.modules.audit.service.AuditReportService.AuditEntryPage;
import com.setupsworks.meno.modules.audit.service.AuditReportService.AuditOptions;
import com.setupsworks.meno.modules.audit.service.AuditReportService.Query;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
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

    AuditController(AuditReportService service) {
        this.service = service;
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
