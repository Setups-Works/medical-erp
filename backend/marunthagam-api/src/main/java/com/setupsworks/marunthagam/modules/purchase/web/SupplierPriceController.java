package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.AgreedRateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierPricePageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierPriceResponse;
import com.setupsworks.marunthagam.modules.purchase.service.SupplierPriceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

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

/**
 * Supplier price list (PTY-11). Permissions are checked here; tenant from the token only. The base path is
 * shared with the supplier master; the sub-paths belong to purchase.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/suppliers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Supplier prices", description = "The rate agreed with a supplier for each medicine, next to the last "
        + "rate actually bought at.")
@RequiresPermission("purchase.supplierprice.view")
class SupplierPriceController {

    private final SupplierPriceService service;

    SupplierPriceController(SupplierPriceService service) {
        this.service = service;
    }

    @Operation(summary = "A supplier's price list (page envelope)",
            description = "Medicines that have an agreed rate with the supplier or were bought from it (posted "
                    + "purchases), by name. q searches name and code (2+ characters). Rates are decimal text.")
    @ApiResponse(responseCode = "200", description = "The supplier and one page of prices")
    @ApiResponse(responseCode = "400", description = "PURCHASE_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also another tenant's supplier)")
    @GetMapping("/{supplierId}/prices")
    SupplierPricePageResponse listPrices(@PathVariable UUID supplierId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(supplierId, q, page, size);
    }

    @Operation(summary = "Set the agreed rate of a medicine for a supplier",
            description = "Creates the rate, or changes it when one exists (then If-Match = its version is "
                    + "required). Rate above 0 with up to 4 decimals, as text. Saving the same rate keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the version")
    @ApiResponse(responseCode = "400", description = "PURCHASE_RATE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND, PURCHASE_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "PURCHASE_ITEM_INACTIVE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (a rate exists and no If-Match)")
    @RequiresPermission("purchase.supplierprice.manage")
    @PutMapping(path = "/{supplierId}/prices/{itemId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SupplierPriceResponse> setAgreedRate(@PathVariable UUID supplierId, @PathVariable UUID itemId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody AgreedRateRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        SupplierPriceResponse p = service.setAgreedRate(supplierId, itemId, r, version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    @Operation(summary = "Remove the agreed rate of a medicine for a supplier", description = "If-Match = its version.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND, PURCHASE_PRICE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("purchase.supplierprice.manage")
    @DeleteMapping("/{supplierId}/prices/{itemId}")
    ResponseEntity<Void> removeAgreedRate(@PathVariable UUID supplierId, @PathVariable UUID itemId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.removeAgreedRate(supplierId, itemId, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.noContent().build();
    }
}
