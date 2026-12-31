package com.setupsworks.marunthagam.modules.catalog.web;

import java.net.URI;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateItemRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemAddOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemCreatedResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemAddService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Add medicine (/masters/items/new, CAT-01). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.manage")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemAddController {

    private final ItemAddService service;

    ItemAddController(ItemAddService service) {
        this.service = service;
    }

    @Operation(summary = "Lists for the Add medicine form: manufacturers, dosage forms, schedules, departments, natures, "
            + "categories, therapeutic classes, storage conditions, units and the GST rates in force")
    @ApiResponse(responseCode = "200", description = "The form lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/add-options")
    ItemAddOptionsResponse addOptions() {
        return service.options();
    }

    @Operation(summary = "Add a medicine",
            description = "One transaction: the medicine with its identity, control and tax fields, its barcodes (typed "
                    + "or scanned codes, plus an own-label EAN-13 when generateBarcode is true) and the audit entry. "
                    + "Only the name is required; schedule, Rx, HSN and GST can wait for the pharmacist. The HSN's GST "
                    + "mapping wins; only a non-pharma medicine without one may carry its own taxRateId. "
                    + "Masters that don't exist yet are added with it: the manufacturer, marketer and brand by name, "
                    + "categoryName / therapeuticClassName / packUnitName when the matching id is not sent, and the "
                    + "salts and composition when referenceId is sent. "
                    + "Needs catalog.item.manage.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version, Location = the medicine")
    @ApiResponse(responseCode = "400", description = "Field errors, CATALOG_SCHEDULE_UNKNOWN, CATALOG_PACK_QUANTITY_INVALID, "
            + "CATALOG_DEPARTMENT_UNKNOWN, CATALOG_NATURE_UNKNOWN, CATALOG_CATEGORY_NOT_FOUND, CATALOG_CLASS_NOT_FOUND, "
            + "CATALOG_STORAGE_NOT_FOUND, CATALOG_UNIT_NOT_FOUND, TAX_RATE_NOT_FOUND, CATALOG_BARCODE_INVALID, "
            + "CATALOG_CATEGORY_INACTIVE, CATALOG_CLASS_INACTIVE, CATALOG_UNIT_INACTIVE, CATALOG_UNIT_NAME_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_CODE_TAKEN, CATALOG_ITEM_DUPLICATE, "
            + "CATALOG_DUPLICATE_BARCODE, CATALOG_BARCODE_GENERATE_FAILED")
    @ApiResponse(responseCode = "422", description = "CATALOG_ITEM_BATCH_REQUIRED, CATALOG_ITEM_TAX_FROM_HSN, "
            + "CATALOG_ITEM_OWN_GST_NOT_ALLOWED, CATALOG_ITEM_UNIT_PACK_REQUIRED, CATALOG_ITEM_UNIT_SAME, "
            + "CATALOG_ITEM_UNIT_NO_CONVERSION, CATALOG_BARCODE_LIMIT")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemCreatedResponse> createItem(@Valid @RequestBody CreateItemRequest request) {
        ItemCreatedResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/items/" + created.item().id()))
                .header(HttpHeaders.ETAG, Versions.etag(created.item().version())).body(created);
    }
}
