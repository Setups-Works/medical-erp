package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.service.WarehouseService;
import com.setupsworks.marunthagam.modules.tenancy.service.WarehouseService.Change;
import com.setupsworks.marunthagam.modules.tenancy.service.WarehouseService.Warehouse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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

/** Warehouses of a branch (MKT-06). Permission checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/warehouses", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Warehouses", description = "Godowns and cold rooms of a branch.")
class WarehouseController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    private static final String CODE = "^[A-Za-z0-9/_-]{1,30}$";

    private final WarehouseService service;

    WarehouseController(WarehouseService service) {
        this.service = service;
    }

    @Operation(summary = "Warehouses by branch then name", description = "branchId and active = true / false filter the list.")
    @ApiResponse(responseCode = "200", description = "The warehouses")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    List<Warehouse> listWarehouses(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) Boolean active) {
        return service.list(branchId, active);
    }

    @Operation(summary = "Add a warehouse to a branch")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_BRANCH_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "TENANCY_WAREHOUSE_NAME_TAKEN, TENANCY_WAREHOUSE_CODE_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Warehouse> createWarehouse(@Valid @RequestBody WarehouseRequest r) {
        Warehouse w = service.create(change(r, 0));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(w.version())).body(w);
    }

    @Operation(summary = "Change a warehouse (whole set of values)", description = "If-Match: its version. The branch "
            + "can't change. Saving without changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_WAREHOUSE_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "TENANCY_WAREHOUSE_NAME_TAKEN, TENANCY_WAREHOUSE_CODE_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Warehouse> updateWarehouse(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody WarehouseRequest r) {
        Warehouse w = service.update(id, change(r, Versions.fromIfMatch(ifMatch)));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(w.version())).body(w);
    }

    private static Change change(WarehouseRequest r, long version) {
        return new Change(r.branchId(), r.code().trim().toUpperCase(Locale.ROOT), r.name().trim(),
                Boolean.TRUE.equals(r.coldRoom()), r.active() == null || r.active(), version);
    }

    /** Limits follow warehouse (V202612182000): code 1–30 letters, digits, - _ /; name 1–100. */
    record WarehouseRequest(
            @NotNull UUID branchId,
            @NotBlank @Pattern(regexp = CODE, message = "Use letters, digits, hyphen, underscore or slash (up to 30).") String code,
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String name,
            Boolean coldRoom,
            Boolean active) {
    }
}
