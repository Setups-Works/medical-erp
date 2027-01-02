package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.dto.response.PendingOrderLinePageResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PendingOrderLineService;
import com.setupsworks.marunthagam.security.RequiresPermission;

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

/** Pending purchase order lines (PUR-19, /purchase/orders/merge). Permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/purchase-orders/pending-lines", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase orders")
@RequiresPermission("purchase.order.view")
class PendingOrderLineController {

    private final PendingOrderLineService service;

    PendingOrderLineController(PendingOrderLineService service) {
        this.service = service;
    }

    @Operation(summary = "Lines still to come on issued orders (page envelope)",
            description = "Issued orders only; received = what goods received notes (not cancelled) recorded against "
                    + "the line, damaged pieces and free goods not counted. Ordered by supplier, then oldest order. "
                    + "Filters (all optional): supplierId, branchId, q (medicine name or code, or order number, 2+ "
                    + "characters), orderId (repeatable). Needs purchase.order.view.")
    @ApiResponse(responseCode = "200", description = "One page of pending lines")
    @ApiResponse(responseCode = "400", description = "PURCHASE_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PendingOrderLinePageResponse listPendingOrderLines(@RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 100) List<UUID> orderId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(supplierId, branchId, q, orderId, page, size);
    }
}
