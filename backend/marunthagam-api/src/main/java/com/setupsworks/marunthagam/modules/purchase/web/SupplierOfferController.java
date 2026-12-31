package com.setupsworks.marunthagam.modules.purchase.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.service.SupplierOfferService;
import com.setupsworks.marunthagam.modules.purchase.service.SupplierOfferService.LinePage;
import com.setupsworks.marunthagam.modules.purchase.service.SupplierOfferService.OfferLine;
import com.setupsworks.marunthagam.modules.purchase.service.SupplierOfferService.OfferList;
import com.setupsworks.marunthagam.modules.purchase.service.SupplierOfferService.OfferLists;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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

/** Price lists of distributors who are not on Marunthagam (PUR-18, /purchase/marketplace). Permission in the service. */
@RestController
@RequestMapping(path = "/api/v1/supplier-offers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Distributor price lists", description = "Rates, schemes and stock a distributor sent as a file. Needs purchase.offer.manage.")
class SupplierOfferController {

    @Schema(name = "SupplierOfferLineRequest", description = "One line of the file. Decimal text; leave out what the list doesn't say")
    record LineRequest(@Size(max = SupplierOfferService.CODE_MAX) String code,
            @NotBlank @Size(max = SupplierOfferService.NAME_MAX) String name,
            @Size(max = SupplierOfferService.PACK_MAX) String packLabel,
            @Size(max = SupplierOfferService.MAKER_MAX) String manufacturer, @NotBlank @Size(max = 11) String rate,
            @Size(max = 6) String discountPct, @Size(max = 9) String schemeBuy, @Size(max = 9) String schemeFree,
            @Size(max = 13) String stockQty) {
    }

    @Schema(name = "SupplierOfferListRequest", description = "validTo left out: the prices count for validDays from asOf")
    record ListRequest(@NotNull LocalDate asOf, LocalDate validTo, @Size(max = SupplierOfferService.FILE_MAX) String fileName,
            @Size(max = 20) Map<String, @Size(max = 100) String> columns, @NotEmpty List<@Valid @NotNull LineRequest> lines) {
    }

    @Schema(name = "SupplierOfferMatchRequest")
    record MatchRequest(@NotNull UUID itemId) {
    }

    private final SupplierOfferService service;

    SupplierOfferController(SupplierOfferService service) {
        this.service = service;
    }

    @Operation(operationId = "listSupplierOfferLists", summary = "The current price list of each distributor who is not on Marunthagam")
    @GetMapping("/lists")
    OfferLists lists() {
        return service.lists();
    }

    @Operation(operationId = "loadSupplierOfferList", summary = "Load a distributor's price list", description = "Replaces the earlier one. Lines are matched by the supplier's code, an earlier answer or the name. 400 PURCHASE_OFFER_*; 422 PURCHASE_OFFER_SUPPLIER_INACTIVE.")
    @PutMapping(path = "/lists/{supplierId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    OfferList load(@PathVariable UUID supplierId, @Valid @RequestBody ListRequest r) {
        return service.load(supplierId, new SupplierOfferService.NewList(r.asOf(), r.validTo(), r.fileName(), r.columns(),
                r.lines().stream().map(l -> new SupplierOfferService.NewLine(l.code(), l.name(), l.packLabel(), l.manufacturer(),
                        l.rate(), l.discountPct(), l.schemeBuy(), l.schemeFree(), l.stockQty())).toList()));
    }

    @Operation(operationId = "listSupplierOfferLines", summary = "The lines of a price list (page envelope)")
    @GetMapping("/lists/{supplierId}/lines")
    LinePage lines(@PathVariable UUID supplierId, @RequestParam(defaultValue = "false") boolean unmatched,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.lines(supplierId, unmatched, page, size);
    }

    @Operation(operationId = "removeSupplierOfferList", summary = "Remove a distributor's price list", description = "If-Match = the version. Orders already made stay.")
    @DeleteMapping("/lists/{supplierId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID supplierId, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.remove(supplierId, ifMatch);
    }

    @Operation(operationId = "matchSupplierOffer", summary = "Say which of our medicines a line is", description = "Remembered for this supplier's next list.")
    @PostMapping(path = "/lines/{id}/match", consumes = MediaType.APPLICATION_JSON_VALUE)
    OfferLine match(@PathVariable UUID id, @Valid @RequestBody MatchRequest r) {
        return service.match(id, r.itemId());
    }
}
