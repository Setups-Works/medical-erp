package com.setupsworks.marunthagam.modules.inventory.web;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockAdjustmentReasonPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockAdjustmentReasonService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The reasons a stock adjustment can give (platform list, the same for every tenant). */
@RestController
@RequestMapping(path = "/api/v1/stock-adjustment-reasons", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock adjustments", description = "Record, approve, reject and cancel manual stock changes.")
class StockAdjustmentReasonController {

    private final StockAdjustmentReasonService service;

    StockAdjustmentReasonController(StockAdjustmentReasonService service) {
        this.service = service;
    }

    @Operation(summary = "Reasons for a stock adjustment", description = "The active reasons in display order "
            + "(seeded: DAMAGE, THEFT, SAMPLE, CORRECTION); the UI shows this list and never hard-codes it. direction "
            + "is ANY, DECREASE or INCREASE: a line under a DECREASE reason must remove stock, under INCREASE add it "
            + "(builder's rule). Needs inventory.adjustment.view OR inventory.adjustment.create.")
    @ApiResponse(responseCode = "200", description = "The reasons")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission({ "inventory.adjustment.view", "inventory.adjustment.create" })
    @GetMapping
    StockAdjustmentReasonPageResponse listReasons() {
        return service.list();
    }
}
