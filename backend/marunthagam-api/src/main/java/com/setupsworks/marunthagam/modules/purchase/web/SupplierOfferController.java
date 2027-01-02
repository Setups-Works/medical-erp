package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.SupplierOfferListRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.SupplierOfferMatchRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferLinePageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferListResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferListsResponse;
import com.setupsworks.marunthagam.modules.purchase.service.SupplierOfferService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

/** Price lists of distributors who are not on Marunthagam (PUR-18, /purchase/marketplace). Permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/supplier-offers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Distributor price lists", description = "Rates, schemes and stock a distributor sent as a file. Needs purchase.offer.manage.")
@RequiresPermission("purchase.offer.manage")
class SupplierOfferController {

    private final SupplierOfferService service;

    SupplierOfferController(SupplierOfferService service) {
        this.service = service;
    }

    @Operation(operationId = "listSupplierOfferLists", summary = "The current price list of each distributor who is not on Marunthagam")
    @GetMapping("/lists")
    SupplierOfferListsResponse lists() {
        return service.lists();
    }

    @Operation(operationId = "loadSupplierOfferList", summary = "Load a distributor's price list", description = "Replaces the earlier one. Lines are matched by the supplier's code, an earlier answer or the name. 400 PURCHASE_OFFER_*; 422 PURCHASE_OFFER_SUPPLIER_INACTIVE.")
    @PutMapping(path = "/lists/{supplierId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierOfferListResponse load(@PathVariable UUID supplierId, @Valid @RequestBody SupplierOfferListRequest r) {
        return service.load(supplierId, r);
    }

    @Operation(operationId = "listSupplierOfferLines", summary = "The lines of a price list (page envelope)")
    @GetMapping("/lists/{supplierId}/lines")
    SupplierOfferLinePageResponse lines(@PathVariable UUID supplierId, @RequestParam(defaultValue = "false") boolean unmatched,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.lines(supplierId, unmatched, page, size);
    }

    @Operation(operationId = "removeSupplierOfferList", summary = "Remove a distributor's price list", description = "If-Match = the version. Orders already made stay.")
    @DeleteMapping("/lists/{supplierId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID supplierId, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.remove(supplierId, Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "matchSupplierOffer", summary = "Say which of our medicines a line is", description = "Remembered for this supplier's next list.")
    @PostMapping(path = "/lines/{id}/match", consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierOfferLineResponse match(@PathVariable UUID id, @Valid @RequestBody SupplierOfferMatchRequest r) {
        return service.match(id, r);
    }
}
