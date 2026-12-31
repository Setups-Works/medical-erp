package com.setupsworks.marunthagam.modules.taxation.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnSummaryOptionsResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.HsnSummaryResponse;
import com.setupsworks.marunthagam.modules.taxation.service.HsnSummaryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HSN summary (/gst/hsn-summary, GST-02). Read-only. Permission is checked here; tenant from the token. */
@RequiresPermission("taxation.report.view")
@RestController
@RequestMapping(path = "/api/v1/gst/hsn-summary", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "HSN summary", description = "Outward supplies by HSN, for review. Prepares data; files nothing.")
class HsnSummaryController {

    private final HsnSummaryService service;

    HsnSummaryController(HsnSummaryService service) {
        this.service = service;
    }

    @Operation(summary = "HSN summary of posted sales invoices", description = "Lines of POSTED sales invoices dated "
            + "from..to (a draft or cancelled invoice is left out), grouped by HSN, unit and GST rate as GSTR-1 table 12 "
            + "does. Quantity is paid plus free quantity. HSN is the medicine's current HSN as stored; lines without one "
            + "form a row with missing = true. Credit notes and returns are not netted; purchases are not included. "
            + "Money and quantities are decimal strings at 4 dp. This is a summary for review, not a return.")
    @ApiResponse(responseCode = "200", description = "Rows (HSN then rate) and totals")
    @ApiResponse(responseCode = "400", description = "TAX_HSN_SUMMARY_RANGE_INVALID, TAX_HSN_SUMMARY_WINDOW_TOO_LONG, "
            + "COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TAX_HSN_SUMMARY_COMPANY_NOT_FOUND, "
            + "TAX_HSN_SUMMARY_BRANCH_NOT_FOUND (also another tenant's)")
    @GetMapping
    HsnSummaryResponse get(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID companyId, @RequestParam(required = false) UUID branchId) {
        return service.summary(from, to, companyId, branchId);
    }

    @Operation(summary = "Companies and branches for the HSN summary filters", description = "Also the longest period "
            + "in days one report covers (configuration).")
    @ApiResponse(responseCode = "200", description = "The options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    HsnSummaryOptionsResponse options() {
        return service.options();
    }
}
