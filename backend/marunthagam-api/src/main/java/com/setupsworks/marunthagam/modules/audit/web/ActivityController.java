package com.setupsworks.marunthagam.modules.audit.web;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.service.ActivityModule;
import com.setupsworks.marunthagam.modules.audit.service.ActivityTimelineService;
import com.setupsworks.marunthagam.modules.audit.service.ActivityTimelineService.ActivityOptions;
import com.setupsworks.marunthagam.modules.audit.service.ActivityTimelineService.ActivityPage;
import com.setupsworks.marunthagam.modules.audit.service.ActivityTimelineService.Query;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ActivityItem timeline (/activity, DSH-07). Read-only; needs {@code audit.activity.view} (checked in the service). */
@RestController
@Validated
@RequestMapping(path = "/api/v1/activity", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Activity", description = "Recent activity of the people in the business, one line each.")
class ActivityController {

    private final ActivityTimelineService service;

    ActivityController(ActivityTimelineService service) {
        this.service = service;
    }

    @Operation(summary = "Filter lists: the tenant's people and the areas of the product")
    @ApiResponse(responseCode = "200", description = "People (deactivated too) and areas")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ActivityOptions activityOptions() {
        return service.options();
    }

    @Operation(summary = "Recent activity, newest first (page envelope)",
            description = "Filter by person, area of the product, branch and period (from inclusive, to exclusive, "
                    + "ISO-8601 instants). Shows the one-line summary only; values are in the Audit report.")
    @ApiResponse(responseCode = "200", description = "One page of activity")
    @ApiResponse(responseCode = "400", description = "AUDIT_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ActivityPage recentActivity(@RequestParam(required = false) UUID userId,
            @RequestParam(required = false) ActivityModule module, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.recent(new Query(userId, module, branchId, from, to, page, size));
    }
}
