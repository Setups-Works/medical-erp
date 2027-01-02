package com.setupsworks.marunthagam.modules.purchase.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.dto.request.PriceAnalysisFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceItemPageResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PriceAnalysisService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/purchase/price-analysis", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase price analysis", description = "Posted purchase rates by medicine, supplier and time.")
@RequiresPermission("purchase.supplierprice.view")
class PriceAnalysisController {

    private final PriceAnalysisService service;

    PriceAnalysisController(PriceAnalysisService service) {
        this.service = service;
    }

    @Operation(summary = "Medicines with purchase price changes")
    @ApiResponse(responseCode = "200", description = "One page of medicine price summaries")
    @ApiResponse(responseCode = "400", description = "PURCHASE_PRICE_RANGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/items")
    PriceItemPageResponse items(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.items(new PriceAnalysisFilter(supplierId, branchId, from, to, q), page, size);
    }

    @Operation(summary = "Supplier and time history for one medicine")
    @ApiResponse(responseCode = "200", description = "The medicine's posted purchase rate history")
    @ApiResponse(responseCode = "404", description = "PURCHASE_PRICE_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/items/{itemId}")
    PriceDetailResponse detail(@PathVariable UUID itemId,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.detail(itemId, new PriceAnalysisFilter(supplierId, branchId, from, to, null),
                page, size);
    }
}
