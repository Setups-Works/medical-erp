package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.request.ReconciliationView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationRunPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationRunResponse;
import com.setupsworks.marunthagam.modules.inventory.service.ReconciliationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock reconciliation (/inventory/reconciliation, INV-12). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/reconciliation", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock reconciliation", description = "Ledger against balance per batch, and the runs that checked it.")
class ReconciliationController {

    private final ReconciliationService service;

    ReconciliationController(ReconciliationService service) {
        this.service = service;
    }

    @Operation(summary = "Batches whose balance differs from their ledger (page envelope with a summary)",
            description = "Needs inventory.reconciliation.view. Computed live, per batch: balanceQty = stock_balance "
                    + "(0 with no row), ledgerQty = the sum of the batch's movements, difference = balanceQty - "
                    + "ledgerQty (signed). view DRIFT (default) lists only batches where they differ, ALL every batch "
                    + "checked; branchId limits to one branch. summary = batchesChecked and driftCount of the filter "
                    + "plus lastRunAt / lastRunStatus (CLEAN or DRIFT) of the latest recorded run of the tenant "
                    + "(null until one exists). Reconciliation only reports: it never repairs a balance. Actual "
                    + "(counted) vs system stock needs the stock count (INV-09), which is not built. Quantities are "
                    + "4-decimal text.")
    @ApiResponse(responseCode = "200", description = "One page of batches and the summary")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.reconciliation.view")
    @GetMapping
    ReconciliationPageResponse reconciliation(@RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "DRIFT") ReconciliationView view,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.overview(branchId, view, page, size);
    }

    @Operation(summary = "Past reconciliation runs (page envelope, newest first)",
            description = "Needs inventory.reconciliation.view. trigger MANUAL (a person ran it, requestedBy set) or "
                    + "SCHEDULED (the nightly job); status CLEAN or DRIFT; driftCount of batchesChecked.")
    @ApiResponse(responseCode = "200", description = "One page of runs")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.reconciliation.view")
    @GetMapping("/runs")
    ReconciliationRunPageResponse listRuns(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.runs(page, size);
    }

    @Operation(summary = "Run the ledger check now",
            description = "Needs inventory.reconciliation.run. Checks every batch of the tenant (all branches), "
                    + "records the run (MANUAL, with the person) and audits it. It changes no stock and fixes nothing, "
                    + "so it takes no Idempotency-Key: running twice just records two runs. The nightly job (cron "
                    + "meno.inventory.reconciliation.cron, default 02:30 Asia/Kolkata) records SCHEDULED runs and "
                    + "publishes the StockReconciliationFailed event on drift; no alert consumer exists yet.")
    @ApiResponse(responseCode = "201", description = "The recorded run")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.reconciliation.run")
    @PostMapping("/runs")
    ResponseEntity<ReconciliationRunResponse> runNow() {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.runNow());
    }
}
