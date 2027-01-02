package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryChangeRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchDetailResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchMovementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchRecallPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.BatchService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** One batch (/inventory/batches/[id]). Thin: the permission is on each method; the tenant comes from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/batches", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Batches", description = "One batch: facts and stock, movement ledger, block / recall / release.")
class BatchController {

    private final BatchService service;

    BatchController(BatchService service) {
        this.service = service;
    }

    @Operation(summary = "Blocked and recalled batches (page envelope)",
            description = "One row per batch and branch, recalled first. q searches medicine name, code and batch "
                    + "number (2+ characters); status is BLOCKED or RECALLED; totalItems and totalQty cover the whole "
                    + "filtered list. Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, INVENTORY_BATCH_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/recalls")
    BatchRecallPageResponse listRecalls(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) BatchStatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.recalls(q, branchId, status, page, size);
    }

    @Operation(summary = "One batch", description = "With the same batch (medicine, batch number, expiry date) in "
            + "other branches or at other MRPs. ETag = the version. Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "The batch")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_NOT_FOUND (also another tenant's batch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/{id}")
    ResponseEntity<BatchDetailResponse> get(@PathVariable UUID id) {
        return reply(service.get(id));
    }

    @Operation(summary = "Movement ledger of one batch (page envelope)",
            description = "Latest first. qtyChange is signed decimal text. Needs inventory.stock.view.")
    @ApiResponse(responseCode = "200", description = "One page of movements")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_NOT_FOUND (also another tenant's batch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/{id}/movements")
    BatchMovementPageResponse movements(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.movements(id, page, size);
    }

    @Operation(summary = "Block, recall or release a batch", description = "Needs inventory.batch.block and If-Match. "
            + "status is BLOCKED, RECALLED or ACTIVE (release); a reason is required. Applies to the same batch in "
            + "every branch. No stock moves.")
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(responseCode = "400", description = "INVENTORY_BATCH_STATUS_INVALID, INVENTORY_BATCH_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_NOT_FOUND (also another tenant's batch)")
    @ApiResponse(responseCode = "409", description = "INVENTORY_BATCH_STATUS_NOT_ALLOWED, COMMON_VERSION_CONFLICT")
    @RequiresPermission("inventory.batch.block")
    @PostMapping(path = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BatchDetailResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody BatchStatusRequest body,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return reply(service.changeStatus(id, body, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Give a batch a batch category, or take it off", description = "Needs "
            + "inventory.batchcategory.manage and If-Match. categoryId null removes the category. Only this batch row "
            + "changes. The category must be active. Choosing the current one changes nothing. No stock moves.")
    @ApiResponse(responseCode = "200", description = "Changed (or already so)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404",
            description = "INVENTORY_BATCH_NOT_FOUND, INVENTORY_BATCH_CATEGORY_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "INVENTORY_BATCH_CATEGORY_INACTIVE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED")
    @RequiresPermission("inventory.batchcategory.manage")
    @PutMapping(path = "/{id}/category", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BatchDetailResponse> changeCategory(@PathVariable UUID id, @Valid @RequestBody BatchCategoryChangeRequest body,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return reply(service.changeCategory(id, body.categoryId(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<BatchDetailResponse> reply(BatchDetailResponse batch) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(batch.version())).body(batch);
    }
}
