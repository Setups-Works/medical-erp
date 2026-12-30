package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.RackService;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.ItemPlaces;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.Placed;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.Rack;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.RackChange;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.RackItemPage;
import com.setupsworks.marunthagam.modules.catalog.service.RackService.RackPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

/** Rack management (/inventory/racks, CAT-07). Permissions are checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/racks", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Racks", description = "Rack, shelf and bin locations of a branch.")
class RackController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    /** 1-20 letters, digits, hyphen or slash; spaces around it are trimmed and the service stores it upper-case. */
    private static final String CODE = "\\s*[A-Za-z0-9/-]{1,20}\\s*";
    private static final String CODE_MESSAGE = "Use 1 to 20 letters, digits, hyphens or slashes.";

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
    RackPage listRacks(@RequestParam(required = false) UUID branchId,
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
    ResponseEntity<Rack> createRack(@Valid @RequestBody NewRackRequest r) {
        Rack rack = service.create(r.branchId(), new RackChange(r.code(), r.name(), r.note(), true, 0));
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
    ResponseEntity<Rack> updateRack(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody RackUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        Rack rack = service.update(id, new RackChange(r.code(), r.name(), r.note(), r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(rack.version())).body(rack);
    }

    @Operation(operationId = "listRackItems", summary = "The medicines kept on a rack, by name", description = "Needs catalog.rack.view.")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "404", description = "CATALOG_RACK_NOT_FOUND")
    @GetMapping("/{id}/items")
    RackItemPage items(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.items(id, page, size);
    }

    @Operation(operationId = "putItemsOnRack", summary = "Put medicines on a rack (up to 200)",
            description = "Needs catalog.rack.manage. A medicine has one rack per branch, so one kept elsewhere in the branch moves here. All or nothing.")
    @ApiResponse(responseCode = "200", description = "How many moved here, and the rack")
    @ApiResponse(responseCode = "404", description = "CATALOG_RACK_NOT_FOUND, CATALOG_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "CATALOG_RACK_INACTIVE")
    @PostMapping(path = "/{id}/items", consumes = MediaType.APPLICATION_JSON_VALUE)
    Placed place(@PathVariable UUID id, @Valid @RequestBody RackItemsRequest r) {
        return service.place(id, r.itemIds());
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
    ItemPlaces itemRacks(@PathVariable UUID itemId) {
        return service.placesOf(itemId);
    }

    @Schema(name = "RackItemsRequest")
    record RackItemsRequest(@NotNull @Size(min = 1, max = 200) List<@NotNull UUID> itemIds) {
    }

    /** Limits follow rack (V202612051100): code 1-20, name 1-80, note up to 200, no control characters. */
    record NewRackRequest(
            @NotNull UUID branchId,
            @NotBlank @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
            @NotBlank @Size(max = 80) @Pattern(regexp = NO_CONTROL) String name,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String note) {
    }

    record RackUpdateRequest(
            @NotBlank @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
            @NotBlank @Size(max = 80) @Pattern(regexp = NO_CONTROL) String name,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String note,
            @NotNull Boolean active) {
    }
}
