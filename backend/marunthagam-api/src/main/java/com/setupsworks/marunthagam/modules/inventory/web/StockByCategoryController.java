package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.dto.response.StockByCategoryResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockByCategoryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock by batch category (/masters/batch-categories, IJX-03). */
@RestController
@RequestMapping(path = "/api/v1/stock/by-category", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Batch categories", description = "Stock grouped by the batch categories a pharmacy made.")
class StockByCategoryController {

    private final StockByCategoryService service;

    StockByCategoryController(StockByCategoryService service) {
        this.service = service;
    }

    @Operation(summary = "Stock by batch category", description = "Batches with stock, quantity and value per category "
            + "(active ones, and inactive ones that still hold stock) and a last row with no category (null id). "
            + "branchId limits it to one branch. Quantities and money are 4-decimal text. Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "The report")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping
    StockByCategoryResponse report(@RequestParam(required = false) UUID branchId) {
        return service.report(branchId);
    }
}
