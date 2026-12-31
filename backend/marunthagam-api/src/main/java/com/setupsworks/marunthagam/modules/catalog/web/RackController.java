package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateRackRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.RackItemsRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateRackRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemRacksResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackItemPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackPlacedResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.RackResponse;
import com.setupsworks.marunthagam.modules.catalog.service.RackService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Rack management (/inventory/racks, CAT-07). Permissions checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/racks", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.rack.manage")
@Tag(name = "Racks", description = "Rack, shelf and bin locations of a branch.")
class RackController {

    private final RackService service;

    RackController(RackService service) {
        this.service = service;
    }

    @Operation(summary = "Racks by code or name (page envelope)", description = "branchId limits to one branch; q finds "
            + "codes and names containing it (those starting with it first); active = true / false filters. "
            + "itemCount is how many medicines are kept on it.")
    @ApiResponse(responseCode = "200", description = "One page of racks")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_BRANCH_NOT_FOUND (also another tenant's branch)")
    @GetMapping
    @RequiresPermission("catalog.rack.view")
    RackPageResponse listRacks(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(branchId, q, active, page, size);
    }

    @Operation(summary = "Add a rack to a branch", description = "The code is stored upper-case and must be free in "
            + "that branch whatever the case.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_BRANCH_NOT_FOUND (also another tenant's branch)")
    @ApiResponse(responseCode = "409", description = "CATALOG_RACK_CODE_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RackResponse> createRack(@Valid @RequestBody CreateRackRequest request) {
        RackResponse rack = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(rack.version()))
                .body(rack);
    }

    @Operation(summary = "Change a rack (whole set of values)", description = "If-Match: its version. The branch "
            + "cannot change. Saving without changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_RACK_NOT_FOUND (also another tenant's rack)")
    @ApiResponse(responseCode = "409", description = "CATALOG_RACK_CODE_TAKEN, CATALOG_RACK_NOT_EMPTY (made inactive while it holds medicines), COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RackResponse> updateRack(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateRackRequest request) {
        RackResponse rack = service.update(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(rack.version())).body(rack);
    }

    @Operation(operationId = "listRackItems", summary = "The medicines kept on a rack, by name", description = "Needs catalog.rack.view.")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "404", description = "CATALOG_RACK_NOT_FOUND")
    @GetMapping("/{id}/items")
    @RequiresPermission("catalog.rack.view")
    RackItemPageResponse items(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.items(id, page, size);
    }

    @Operation(operationId = "putItemsOnRack", summary = "Put medicines on a rack (up to 200)",
            description = "Needs catalog.rack.manage. A medicine has one rack per branch, so one kept elsewhere in the branch moves here. All or nothing.")
    @ApiResponse(responseCode = "200", description = "How many moved here, and the rack")
    @ApiResponse(responseCode = "404", description = "CATALOG_RACK_NOT_FOUND, CATALOG_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "CATALOG_RACK_INACTIVE, COMMON_VERSION_CONFLICT (someone else placed one of them at the same moment)")
    @PostMapping(path = "/{id}/items", consumes = MediaType.APPLICATION_JSON_VALUE)
    RackPlacedResponse place(@PathVariable UUID id, @Valid @RequestBody RackItemsRequest request) {
        return service.place(id, request);
    }

    @Operation(operationId = "takeItemOffRack", summary = "Take a medicine off a rack", description = "Needs catalog.rack.manage.")
    @ApiResponse(responseCode = "204", description = "It is not on this rack")
    @ApiResponse(responseCode = "404", description = "CATALOG_RACK_NOT_FOUND")
    @DeleteMapping("/{id}/items/{itemId}")
    ResponseEntity<Void> takeOff(@PathVariable UUID id, @PathVariable UUID itemId) {
        service.takeOff(id, itemId);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "getItemRacks", summary = "The rack of a medicine at each branch", description = "Needs catalog.rack.view.")
    @ApiResponse(responseCode = "200", description = "Branches that have set one; empty when none has")
    @GetMapping("/of-item/{itemId}")
    @RequiresPermission("catalog.rack.view")
    ItemRacksResponse itemRacks(@PathVariable UUID itemId) {
        return service.placesOf(itemId);
    }
}
