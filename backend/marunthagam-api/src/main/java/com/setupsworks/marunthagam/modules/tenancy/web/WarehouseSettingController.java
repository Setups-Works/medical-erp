package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.service.WarehouseSettingService;
import com.setupsworks.marunthagam.modules.tenancy.service.WarehouseSettingService.BranchSetting;
import com.setupsworks.marunthagam.modules.tenancy.service.WarehouseSettingService.Change;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Warehouse settings of each branch (MKT-06, /admin/warehouses). Permission checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/warehouse-settings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Warehouse settings", description = "Default receiving and issuing warehouse of each branch.")
class WarehouseSettingController {

    private final WarehouseSettingService service;

    WarehouseSettingController(WarehouseSettingService service) {
        this.service = service;
    }

    @Operation(summary = "Every branch with its default warehouses",
            description = "A branch with no setting yet has version 0 and no defaults.")
    @ApiResponse(responseCode = "200", description = "The branches")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    List<BranchSetting> listWarehouseSettings() {
        return service.list();
    }

    @Operation(summary = "Set a branch's default warehouses (whole set of values)",
            description = "If-Match: the branch's setting version (0 when it has none). Either default may be null to "
                    + "clear it. Saving without changes keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "TENANCY_DEFAULT_WAREHOUSE_INVALID (not an active warehouse of this branch)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_BRANCH_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{branchId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BranchSetting> updateWarehouseSetting(@PathVariable UUID branchId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody WarehouseSettingRequest r) {
        BranchSetting s = service.update(branchId,
                new Change(r.defaultInWarehouseId(), r.defaultOutWarehouseId(), Versions.fromIfMatch(ifMatch)));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    record WarehouseSettingRequest(UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {
    }
}
