package com.setupsworks.marunthagam.modules.pricing.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreatePriceListRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.PriceRateRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdatePriceListRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceListResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceListSetResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRatePageResponse;
import com.setupsworks.marunthagam.modules.pricing.service.PriceListService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Price lists (/wholesale/price-lists, PRC-02). Permissions are checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/price-lists", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Price lists", description = "Named lists of selling rates before GST.")
class PriceListController {

    private static final String VIEW = "pricing.pricelist.view";
    private static final String MANAGE = "pricing.pricelist.manage";

    private final PriceListService service;

    PriceListController(PriceListService service) {
        this.service = service;
    }

    @Operation(summary = "All price lists")
    @ApiResponse(responseCode = "200", description = "The lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission(VIEW)
    PriceListSetResponse listPriceLists() {
        return service.lists();
    }

    @Operation(summary = "Add a price list")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "409", description = "PRICING_PRICE_LIST_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission(MANAGE)
    PriceListResponse createPriceList(@Valid @RequestBody CreatePriceListRequest r) {
        return service.create(r);
    }

    @Operation(summary = "Rename a price list or switch it off or on", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "PRICING_PRICE_LIST_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "PRICING_PRICE_LIST_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<PriceListResponse> updatePriceList(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdatePriceListRequest r) {
        PriceListResponse saved = service.update(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    @Operation(summary = "The rates of one price list (page envelope)")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "404", description = "PRICING_PRICE_LIST_NOT_FOUND")
    @GetMapping("/{id}/items")
    @RequiresPermission(VIEW)
    PriceRatePageResponse listPriceRates(@PathVariable UUID id, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.rates(id, q, page, size);
    }

    @Operation(summary = "Set the rate of a medicine on a price list", description = "Before GST.")
    @ApiResponse(responseCode = "204", description = "Saved")
    @ApiResponse(responseCode = "404", description = "PRICING_PRICE_LIST_NOT_FOUND, PRICING_ITEM_NOT_FOUND")
    @PutMapping(path = "/{id}/items/{itemId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequiresPermission(MANAGE)
    void setPriceRate(@PathVariable UUID id, @PathVariable UUID itemId, @Valid @RequestBody PriceRateRequest r) {
        service.setRate(id, itemId, r);
    }

    @Operation(summary = "Remove a medicine from a price list")
    @ApiResponse(responseCode = "204", description = "Removed, or it was not on the list")
    @DeleteMapping("/{id}/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequiresPermission(MANAGE)
    void removePriceRate(@PathVariable UUID id, @PathVariable UUID itemId) {
        service.removeRate(id, itemId);
    }
}
