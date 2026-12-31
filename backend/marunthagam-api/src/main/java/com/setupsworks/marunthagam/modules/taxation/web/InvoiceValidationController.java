package com.setupsworks.marunthagam.modules.taxation.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceCheckDetailResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceCheckPageResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.MastersCheckResponse;
import com.setupsworks.marunthagam.modules.taxation.service.InvoiceValidationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Invoice validation (/gst/validation, GST-11). Read-only. Permission is checked here; tenant from the token. */
@RequiresPermission("taxation.settings.manage")
@RestController
@RequestMapping(path = "/api/v1/gst/validation", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Invoice validation", description = "GST field checks of invoices and the masters they depend on.")
class InvoiceValidationController {

    private final InvoiceValidationService service;

    InvoiceValidationController(InvoiceValidationService service) {
        this.service = service;
    }

    @Operation(summary = "Check purchase invoices (page envelope + summary)", description = "Invoices dated from..to "
            + "(at most 366 days, at most 2000 invoices). status = DRAFT, POSTED or REVERSED (none = draft and posted). "
            + "outcome = ERRORS, WARNINGS (warnings only) or CLEAN. Problems first. The summary covers every invoice in "
            + "the range, whatever the outcome filter.")
    @ApiResponse(responseCode = "200", description = "One page of checked invoices")
    @ApiResponse(responseCode = "400", description = "TAX_VALIDATION_RANGE_INVALID, TAX_VALIDATION_STATUS_INVALID, "
            + "TAX_VALIDATION_OUTCOME_INVALID, TAX_VALIDATION_TOO_MANY, COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/invoices")
    InvoiceCheckPageResponse listInvoiceChecks(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String outcome,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.invoices(from, to, status, branchId, outcome, page, size);
    }

    @Operation(summary = "Check one purchase invoice", description = "Its issues and every line with the rate the HSN "
            + "masters give on the supplier's invoice date.")
    @ApiResponse(responseCode = "200", description = "The invoice's check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TAX_VALIDATION_INVOICE_NOT_FOUND (also another tenant's invoice)")
    @GetMapping("/invoices/{id}")
    InvoiceCheckDetailResponse getInvoiceCheck(@PathVariable UUID id) {
        return service.invoice(id);
    }

    @Operation(summary = "Check the masters invoices depend on", description = "Active medicines without an HSN (first "
            + "100 and the count), HSN codes in use with no GST rate today, and active parties whose GSTIN fails the "
            + "check character or disagrees with their state.")
    @ApiResponse(responseCode = "200", description = "The masters check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/masters")
    MastersCheckResponse getMastersCheck() {
        return service.masters();
    }
}
