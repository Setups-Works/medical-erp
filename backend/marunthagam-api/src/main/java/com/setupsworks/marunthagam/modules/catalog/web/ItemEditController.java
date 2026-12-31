package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.UpdateItemRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemFormOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService;
import com.setupsworks.marunthagam.security.RequiresPermission;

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

/** One medicine: read it and change it (/masters/items/[id]/edit, CAT-01). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemEditController {

    private final ItemEditService service;

    ItemEditController(ItemEditService service) {
        this.service = service;
    }

    @Operation(summary = "Lists for the medicine form: every active manufacturer, dosage forms in use, schedules")
    @ApiResponse(responseCode = "200", description = "The form lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("catalog.item.manage")
    @GetMapping("/form-options")
    ItemFormOptionsResponse itemFormOptions() {
        return service.formOptions();
    }

    @Operation(summary = "One medicine", description = "ETag = the medicine's version; send it back in If-Match.")
    @ApiResponse(responseCode = "200", description = "The medicine")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @RequiresPermission("catalog.item.view")
    @GetMapping("/{id}")
    ResponseEntity<ItemResponse> getItem(@PathVariable UUID id) {
        ItemResponse item = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(item.version())).body(item);
    }

    @Operation(summary = "Change a medicine (whole set of details)",
            description = "If-Match: the medicine's version. Blank text clears a field. manufacturerName picks your "
                    + "manufacturer with that name (ignoring case) or adds it. Saving without changes keeps the "
                    + "version. Audited with the changed values. A new marketer and brand are added too, and the salts and "
                    + "composition when the medicine came from the reference or referenceId is sent. classification "
                    + "files the medicine under a category, therapeutic class and pack unit by id, or by name (added "
                    + "when new); without it they stay as they are. A pack unit can be set once, not changed.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_SCHEDULE_UNKNOWN, CATALOG_PACK_QUANTITY_INVALID, "
            + "COMMON_IF_MATCH_INVALID, CATALOG_CATEGORY_NOT_FOUND, CATALOG_CLASS_NOT_FOUND, CATALOG_UNIT_NOT_FOUND, "
            + "CATALOG_CATEGORY_INACTIVE, CATALOG_CLASS_INACTIVE, CATALOG_UNIT_INACTIVE, CATALOG_UNIT_NAME_INVALID, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_CODE_TAKEN, COMMON_VERSION_CONFLICT, "
            + "CATALOG_ITEM_UNIT_FIXED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("catalog.item.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemResponse> updateItem(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateItemRequest request) {
        ItemResponse item = service.update(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(item.version())).body(item);
    }
}
