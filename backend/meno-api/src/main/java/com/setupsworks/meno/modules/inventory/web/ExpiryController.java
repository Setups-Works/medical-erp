package com.setupsworks.meno.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.meno.modules.inventory.service.ExpiryDashboardService;
import com.setupsworks.meno.modules.inventory.service.ExpiryDashboardService.ExpiryPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Expiry dashboard (/inventory/expiry, INV-05, {@code inventory.stock.view}). Permission is checked in the service. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/expiry", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Expiry dashboard", description = "Batches with stock that are expired or about to expire.")
class ExpiryController {

    private final ExpiryDashboardService service;

    ExpiryController(ExpiryDashboardService service) {
        this.service = service;
    }

    @Operation(summary = "Batches expiring soon or already expired (page envelope with a tab summary)",
            description = "window is one of the configured windows (meno.inventory.expiry-windows-days, default 30, "
                    + "60, 90; sent back in 'windows' so the UI never hard-codes them) or EXPIRED; default is the "
                    + "smallest window. A window of N days lists batches with stock and 0 to N days left, so it is "
                    + "CUMULATIVE (60 includes the 30 batches). EXPIRED lists batches with stock whose expiry date is "
                    + "before today (Asia/Kolkata calendar day). Earliest expiry first. q searches medicine name, code "
                    + "and batch number (2+ characters); branchId limits to one branch. summary has one entry per "
                    + "window and EXPIRED (batch count, quantity, value) for the same branch and search filters. "
                    + "Quantities and money are decimal text with 4 decimals; value = qty x landed cost (else "
                    + "purchase rate), null when neither is known (unconfirmed valuation rule). actions lists "
                    + "RETURN_TO_SUPPLIER, DISCOUNT and TRANSFER, all available=false with the reason: the modules "
                    + "they need are not built. These rules are the builder's, Prakalya to confirm.")
    @ApiResponse(responseCode = "200", description = "One page of batches, the windows, the summary and the actions")
    @ApiResponse(responseCode = "400", description = "INVENTORY_EXPIRY_WINDOW_INVALID, INVENTORY_SEARCH_TOO_SHORT, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @GetMapping
    ExpiryPage listExpiry(@RequestParam(required = false) @Size(max = 10) String window,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.get(window, branchId, q, page, size);
    }
}
