package com.setupsworks.marunthagam.modules.catalog.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.MergeItemsRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemMergeResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemMergeService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Merging a duplicate medicine into another (CAT-11). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.merge")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemMergeController {

    private final ItemMergeService service;

    ItemMergeController(ItemMergeService service) {
        this.service = service;
    }

    @Operation(summary = "Merge a duplicate medicine into another (final, no unmerge)",
            description = "keepId survives, mergeId is made inactive and points at it; it stays readable but can't be "
                    + "edited or reactivated. Both must be active, not merged before, and share manufacturer, "
                    + "dosage form and schedule. keepVersion / mergeVersion are the versions you saw (ETag). "
                    + "Needs catalog.item.merge. Audited on both medicines.")
    @ApiResponse(responseCode = "200", description = "Merged; the surviving medicine (ETag = its new version) and "
            + "the merged id")
    @ApiResponse(responseCode = "400", description = "Field errors (ids and versions are required)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "CATALOG_ITEM_MERGE_SAME, CATALOG_ITEM_MERGE_INACTIVE, "
            + "CATALOG_ITEM_MERGE_ALREADY_MERGED, CATALOG_ITEM_MERGE_MISMATCH (errors[] names each field)")
    @PostMapping(path = "/merge", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemMergeResponse> mergeItems(@Valid @RequestBody MergeItemsRequest request) {
        ItemMergeResponse result = service.merge(request);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(result.item().version())).body(result);
    }
}
