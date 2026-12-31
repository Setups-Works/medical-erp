package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.StorageConditionRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.StorageConditionResponse;
import com.setupsworks.marunthagam.modules.catalog.service.StorageConditionService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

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

/** Storage conditions (/masters/categories, CAT-06). Permission checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/storage-conditions", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.manage")
@Tag(name = "Storage conditions", description = "How medicines are stored: temperature range and cold chain.")
class StorageConditionController {

    private final StorageConditionService service;

    StorageConditionController(StorageConditionService service) {
        this.service = service;
    }

    @Operation(summary = "All storage conditions by name", description = "active = true / false filters by status.")
    @ApiResponse(responseCode = "200", description = "The storage conditions")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    List<StorageConditionResponse> listStorageConditions(@RequestParam(required = false) Boolean active) {
        return service.list(active);
    }

    @Operation(summary = "Add a storage condition")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "CATALOG_STORAGE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_STORAGE_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StorageConditionResponse> createStorageCondition(@Valid @RequestBody StorageConditionRequest request) {
        StorageConditionResponse condition = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(condition.version()))
                .body(condition);
    }

    @Operation(summary = "Change a storage condition (whole set of values)", description = "If-Match: its version. "
            + "Saving without changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_STORAGE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_STORAGE_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "CATALOG_STORAGE_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StorageConditionResponse> updateStorageCondition(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody StorageConditionRequest request) {
        StorageConditionResponse condition = service.update(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(condition.version())).body(condition);
    }
}
