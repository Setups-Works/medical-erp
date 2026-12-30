package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeKindResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodePageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.LabelOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.service.BarcodeService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Barcode management (/masters/barcodes, CAT-04): every barcode of the business with its medicine, and the scan lookup.
 * Adding and removing barcodes is done on the medicine ({@link ItemBarcodeController}). Permissions checked here; tenant
 * from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/barcodes", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Barcodes", description = "Barcodes of the medicines: search, scan lookup and the kinds.")
class BarcodeController {

    private final BarcodeService service;

    BarcodeController(BarcodeService service) {
        this.service = service;
    }

    @Operation(summary = "Barcodes with their medicine (page envelope)",
            description = "q (2+ letters) matches the code or the medicine's name or code anywhere, codes starting with "
                    + "it first; kind filters by EAN13, EAN8, UPCA, GTIN14, INTERNAL or OTHER. By medicine name.")
    @ApiResponse(responseCode = "200", description = "One page of barcodes")
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_BARCODE_KIND_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BarcodePageResponse listBarcodes(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 10) String kind,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.search(q, kind, page, size);
    }

    @Operation(summary = "The barcode kinds, for the filter")
    @ApiResponse(responseCode = "200", description = "The kinds")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/kinds")
    List<BarcodeKindResponse> barcodeKinds() {
        return service.kinds();
    }

    @Operation(summary = "Options of the label print screen (INV-15)",
            description = "Label sizes in millimetres, the fields a label can show and the most labels in one job. All "
                    + "from configuration (meno.catalog.labels.*), the same for every business. Needs catalog.barcode.print.")
    @ApiResponse(responseCode = "200", description = "The options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/label-options")
    @RequiresPermission("catalog.barcode.print")
    LabelOptionsResponse labelOptions() {
        return service.labelOptions();
    }

    @Operation(summary = "What a scanned code finds", description = "The barcode and its medicine, ignoring case.")
    @ApiResponse(responseCode = "200", description = "The barcode and its medicine")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_BARCODE_NOT_FOUND (also another business's barcode)")
    @GetMapping("/lookup")
    BarcodeResponse lookupBarcode(@RequestParam @NotBlank @Size(max = 60) String code) {
        return service.lookup(code);
    }
}
