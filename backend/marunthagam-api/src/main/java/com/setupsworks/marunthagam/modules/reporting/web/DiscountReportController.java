package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.DiscountReportService;
import com.setupsworks.marunthagam.modules.reporting.service.DiscountReportService.ItemPage;
import com.setupsworks.marunthagam.modules.reporting.service.DiscountReportService.UserPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Discount report (RPT-15, {@code reporting.discount.view}). Permission is checked in the service; tenant from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/reports/discounts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Discount report", description = "How much discount was given, by medicine and by user.")
class DiscountReportController {

    private final DiscountReportService service;

    DiscountReportController(DiscountReportService service) {
        this.service = service;
    }

    @Operation(operationId = "discountReportItems", summary = "Discount given, medicine by medicine (page envelope)",
            description = "Posted invoices only, lines with a discount only; biggest discount first. gross is the value "
                    + "before discount (qty x rate), discountPct is discount over gross. from / to are inclusive "
                    + "dates on the invoice date; q (2+ letters) matches the medicine name or code.")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/items")
    ItemPage items(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.items(branchId, from, to, q, page, size);
    }

    @Operation(summary = "Discount given, user by user (page envelope)",
            description = "Posted invoices with a bill discount, grouped by the user who created the bill; biggest "
                    + "discount first. userName is empty for bills with no recorded user. q (2+ letters) matches the user's name.")
    @ApiResponse(responseCode = "200", description = "One page of users")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/users")
    UserPage users(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.users(branchId, from, to, q, page, size);
    }
}
