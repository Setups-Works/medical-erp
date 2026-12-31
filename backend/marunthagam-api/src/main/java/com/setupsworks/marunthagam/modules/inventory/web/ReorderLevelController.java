package com.setupsworks.marunthagam.modules.inventory.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.inventory.service.ReorderLevelService;
import com.setupsworks.marunthagam.modules.inventory.service.ReorderLevelService.LevelChange;
import com.setupsworks.marunthagam.modules.inventory.service.ReorderLevelService.ReorderLevel;
import com.setupsworks.marunthagam.modules.inventory.service.ReorderLevelService.ReorderLevelPage;
import com.setupsworks.marunthagam.modules.inventory.service.ReorderLevelService.Saved;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reorder levels per medicine and branch (INV-06). Permissions are checked in the service; tenant from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/reorder-levels", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Reorder levels", description = "Minimum, maximum and reorder quantity per medicine and branch.")
class ReorderLevelController {

    /** Non-negative decimal text: up to 14 digits and 4 decimals, as the numeric(18,4) column holds. */
    private static final String QTY = "[0-9]{1,14}(\\.[0-9]{1,4})?";
    private static final String QTY_MESSAGE = "Use a number with up to 4 decimals, like 10 or 2.5.";

    private final ReorderLevelService service;

    ReorderLevelController(ReorderLevelService service) {
        this.service = service;
    }

    @Operation(summary = "Reorder levels that are set (page envelope)",
            description = "By medicine name then branch. q searches name and code (2+ characters); branchId limits to "
                    + "one branch. Needs inventory.lowstock.view or inventory.reorder.manage. Each item's version is "
                    + "the If-Match for changing or removing it. Quantities are 4-decimal text.")
    @ApiResponse(responseCode = "200", description = "One page of levels")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @GetMapping
    ReorderLevelPage listLevels(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(branchId, q, page, size);
    }

    @Operation(summary = "Set the reorder level of a medicine at a branch (create or change)",
            description = "Needs inventory.reorder.manage. The whole level is sent every time. minQty is required (0 or "
                    + "more); maxQty, when sent, must not be below minQty; reorderQty, when sent, must be more than 0. "
                    + "Creating (no level yet) needs no If-Match and answers 201; changing an existing level needs "
                    + "If-Match = its version (428 without it, 409 when stale or when the level was removed) and "
                    + "answers 200; sending the same values changes nothing. The branch and the medicine must be "
                    + "your own. The ETag of the answer is the new version.")
    @ApiResponse(responseCode = "200", description = "Changed (or unchanged); ETag = its version")
    @ApiResponse(responseCode = "201", description = "Created; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), COMMON_IF_MATCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ITEM_NOT_FOUND, INVENTORY_BRANCH_NOT_FOUND (also "
            + "another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "INVENTORY_REORDER_MAX_BELOW_MIN, INVENTORY_REORDER_QTY_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (the level exists and no If-Match)")
    @PutMapping(path = "/{itemId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ReorderLevel> saveLevel(@PathVariable UUID itemId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ReorderLevelRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        Saved saved = service.save(itemId, r.branchId(), new LevelChange(r.minQty(), r.maxQty(), r.reorderQty()),
                version);
        ReorderLevel l = saved.level();
        ResponseEntity.BodyBuilder res = saved.created()
                ? ResponseEntity.created(URI.create("/api/v1/stock/reorder-levels/" + l.itemId() + "?branchId="
                        + l.branchId()))
                : ResponseEntity.ok();
        return res.header(HttpHeaders.ETAG, Versions.etag(l.version())).body(l);
    }

    @Operation(summary = "Remove the reorder level of a medicine at a branch",
            description = "Needs inventory.reorder.manage and If-Match = the level's version. The medicine then no "
                    + "longer appears on the Low stock page for that branch. The removal is audited.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_REORDER_LEVEL_NOT_FOUND, INVENTORY_ITEM_NOT_FOUND, "
            + "INVENTORY_BRANCH_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @DeleteMapping("/{itemId}")
    ResponseEntity<Void> removeLevel(@PathVariable UUID itemId, @RequestParam UUID branchId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.remove(itemId, branchId, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.noContent().build();
    }

    /** Limits follow item_branch_setting (V202612051400); the cross-field rules are checked in the service. */
    @Schema(name = "ReorderLevelRequest")
    record ReorderLevelRequest(
            @NotNull UUID branchId,
            @NotNull @Pattern(regexp = QTY, message = QTY_MESSAGE) String minQty,
            @Pattern(regexp = QTY, message = QTY_MESSAGE) String maxQty,
            @Pattern(regexp = QTY, message = QTY_MESSAGE) String reorderQty) {
    }
}
