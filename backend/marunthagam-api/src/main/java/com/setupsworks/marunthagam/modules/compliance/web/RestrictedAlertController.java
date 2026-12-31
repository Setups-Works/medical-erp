package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.dto.response.RestrictedAlertCheckResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RestrictedAlertOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RestrictedAlertPageResponse;
import com.setupsworks.marunthagam.modules.compliance.service.RestrictedAlertService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Restricted medicine alerts (/compliance/alerts, CMP-09). Read only; permission is checked here and the
 * tenant comes from the token. Built from what the pharmacy recorded: Marunthagam ships no rule.
 */
@RestController
@RequestMapping(path = "/api/v1/compliance/restricted-alerts", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.alerts.view")
@Tag(name = "Restricted medicine alerts",
        description = "The warnings and steps counter billing will show for restricted medicines, from the pharmacy's own drug classification.")
class RestrictedAlertController {

    private final RestrictedAlertService service;

    RestrictedAlertController(RestrictedAlertService service) {
        this.service = service;
    }

    @Operation(summary = "Restricted medicines with their alerts (page envelope)",
            description = "Active medicines under a schedule other than the 'no schedule' one, or with the prescription "
                    + "flag on, by schedule then name. Each carries warnings (PRESCRIPTION_REQUIRED, REGISTER_REQUIRED, "
                    + "RETENTION; status REQUIRED, NOT_REQUIRED or NOT_CONFIRMED) built only from what the pharmacy "
                    + "recorded in Drug classification, and any ACTIVE banned or recalled entry. Filters (optional): q "
                    + "(2+ characters over name, generic name, code), schedule (a code from /options), onlyBanned. size "
                    + "defaults to meno.compliance.alerts.default-page-size, at most max-page-size. summary counts the "
                    + "whole list. Needs compliance.alerts.view.")
    @ApiResponse(responseCode = "200", description = "One page of alerts and the counts")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ALERT_SEARCH_TOO_SHORT, "
            + "COMPLIANCE_ALERT_SCHEDULE_INVALID, COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    RestrictedAlertPageResponse listRestrictedAlerts(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String schedule,
            @RequestParam(required = false) Boolean onlyBanned, @RequestParam(required = false) @Min(0) Integer page,
            @RequestParam(required = false) Integer size) {
        return service.list(new RestrictedAlertService.Filters(q, schedule, onlyBanned), page, size);
    }

    @Operation(summary = "Choices for the restricted medicine alerts screen",
            description = "The drug schedules with whether the pharmacy has recorded their rules (RECORDED, "
                    + "PARTLY_RECORDED, NOT_CONFIRMED), the limits, and mode: ADVISORY while billing does not show "
                    + "these alerts.")
    @ApiResponse(responseCode = "200", description = "The choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    RestrictedAlertOptionsResponse getRestrictedAlertOptions() {
        return service.options();
    }

    @Operation(summary = "The alert for one medicine",
            description = "The seam counter billing will call: the same alert as a list row for any medicine of the "
                    + "business (restricted=false and no warnings for an unrestricted one). mode is always ADVISORY: "
                    + "nothing is shown or refused at the sale yet. Needs compliance.alerts.view.")
    @ApiResponse(responseCode = "200", description = "The alert")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (itemId missing or not a UUID)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_ALERT_ITEM_NOT_FOUND (also another business's)")
    @GetMapping("/check")
    RestrictedAlertCheckResponse checkRestrictedMedicine(@RequestParam UUID itemId) {
        return service.check(itemId);
    }
}
