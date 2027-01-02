package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryCreateRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchCategoryUpdateRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchCategoryPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchCategoryResponse;
import com.setupsworks.marunthagam.modules.inventory.service.BatchCategoryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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

/** Batch category master (/masters/batch-categories, IJX-03). The permission is on each method; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/batch-categories", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Batch categories", description = "Groups a pharmacy makes for its batches, such as cold chain or high value.")
class BatchCategoryController {

    private final BatchCategoryService service;

    BatchCategoryController(BatchCategoryService service) {
        this.service = service;
    }

    @Operation(summary = "Batch categories by code or name (page envelope)", description = "q finds codes and names "
            + "containing it (those starting with it first); active = true / false filters. counts gives the active "
            + "and inactive categories that match q, whatever the active filter. Giving a batch a category and "
            + "reporting by category are NOT built yet.")
    @ApiResponse(responseCode = "200", description = "One page of batch categories")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.batchcategory.view")
    @GetMapping
    BatchCategoryPageResponse listBatchCategories(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "One batch category", description = "ETag = version. Another business's id is 404.")
    @ApiResponse(responseCode = "200", description = "The batch category")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_CATEGORY_NOT_FOUND")
    @RequiresPermission("inventory.batchcategory.view")
    @GetMapping("/{id}")
    ResponseEntity<BatchCategoryResponse> getBatchCategory(@PathVariable UUID id) {
        BatchCategoryResponse c = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Add a batch category", description = "The code is stored upper-case and must be free "
            + "whatever the case; it cannot be changed later. The name must be free ignoring case and spaces. Send an "
            + "Idempotency-Key (UUID): repeating the request with the same key returns the same category (200, "
            + "Idempotent-Replayed: true).")
    @ApiResponse(responseCode = "201", description = "Added; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "INVENTORY_BATCH_CATEGORY_CODE_TAKEN, "
            + "INVENTORY_BATCH_CATEGORY_NAME_TAKEN")
    @ApiResponse(responseCode = "422", description = "COMMON_IDEMPOTENCY_MISMATCH")
    @RequiresPermission("inventory.batchcategory.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BatchCategoryResponse> createBatchCategory(@Valid @RequestBody BatchCategoryCreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same category")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        BatchCategoryService.Created created = service.create(r, idempotencyKey);
        BatchCategoryResponse c = created.category();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok().header("Idempotent-Replayed", "true")
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/batch-categories/" + c.id()))
                .header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Change a batch category (whole set of values)", description = "If-Match: its version. "
            + "The code cannot change. active = false deactivates it, active = true brings it back. Saving without "
            + "changes keeps the version. Never deleted.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BATCH_CATEGORY_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "INVENTORY_BATCH_CATEGORY_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("inventory.batchcategory.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BatchCategoryResponse> updateBatchCategory(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BatchCategoryUpdateRequest r) {
        BatchCategoryResponse c = service.update(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }
}
