package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateBarcodeRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemBarcodesResponse;
import com.setupsworks.marunthagam.modules.catalog.service.BarcodeService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The barcodes of one medicine (CAT-04). Permissions checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/items/{id}/barcodes", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.manage")
@Tag(name = "Medicines")
class ItemBarcodeController {

    private final BarcodeService service;

    ItemBarcodeController(BarcodeService service) {
        this.service = service;
    }

    @Operation(summary = "A medicine's barcodes")
    @ApiResponse(responseCode = "200", description = "The barcodes, oldest first, with the most one medicine may carry")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping
    @RequiresPermission("catalog.item.view")
    ItemBarcodesResponse getItemBarcodes(@PathVariable UUID id) {
        return service.forItem(id);
    }

    @Operation(summary = "Add a barcode to a medicine",
            description = "The kind is read from the code: 8, 12, 13 or 14 digits must have a right GS1 check digit "
                    + "(EAN-8, UPC-A, EAN-13, GTIN-14); a 13-digit code starting with 2 is the pharmacy's own; any other "
                    + "3 to 48 letters, digits or . _ / - is a supplier's own. Unique in the business ignoring case.")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "400", description = "Field errors, CATALOG_BARCODE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "CATALOG_DUPLICATE_BARCODE, CATALOG_ITEM_MERGED")
    @ApiResponse(responseCode = "422", description = "CATALOG_BARCODE_LIMIT")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BarcodeResponse> addItemBarcode(@PathVariable UUID id, @Valid @RequestBody CreateBarcodeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(id, request));
    }

    @Operation(summary = "Make an own-label barcode for a medicine",
            description = "An EAN-13 starting with 2 (GS1's in-store range) from the business's own counter.")
    @ApiResponse(responseCode = "201", description = "Made")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_MERGED, CATALOG_BARCODE_GENERATE_FAILED")
    @ApiResponse(responseCode = "422", description = "CATALOG_BARCODE_LIMIT")
    @PostMapping("/generate")
    ResponseEntity<BarcodeResponse> generateItemBarcode(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.generate(id));
    }

    @Operation(summary = "Remove a barcode from a medicine")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND, CATALOG_BARCODE_NOT_FOUND (also another tenant's)")
    @DeleteMapping("/{barcodeId}")
    ResponseEntity<Void> removeItemBarcode(@PathVariable UUID id, @PathVariable UUID barcodeId) {
        service.remove(id, barcodeId);
        return ResponseEntity.noContent().build();
    }
}
