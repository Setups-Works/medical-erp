package com.setupsworks.marunthagam.modules.pricing.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;
import com.setupsworks.marunthagam.modules.pricing.service.FreeQtySchemeService;
import com.setupsworks.marunthagam.modules.pricing.service.FreeQtySchemeService.FreeQtyScheme;
import com.setupsworks.marunthagam.modules.pricing.service.FreeQtySchemeService.FreeQtySchemePage;
import com.setupsworks.marunthagam.modules.pricing.service.FreeQtySchemeService.SchemeInput;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Free-quantity schemes (PRC-04). Permissions are checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/free-qty-schemes", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Free-quantity schemes", description = "\"Buy 10, get 1 free\" per medicine, for sales, purchases or both.")
class FreeQtySchemeController {

    private static final String RULES = " RULES (the builder's, Prakalya to confirm): quantities above 0 and below "
            + "100000 with up to 3 decimals; free quantity counts whole slabs only (25 billed under 10 + 1 = 2 free); "
            + "no two active schemes of one medicine may overlap in use and dates. Quantities are decimal text.";

    private final FreeQtySchemeService service;

    FreeQtySchemeController(FreeQtySchemeService service) {
        this.service = service;
    }

    @Operation(summary = "Free-quantity schemes (page envelope)",
            description = "By medicine name, newest start first. q searches medicine name and code (2+ characters); "
                    + "use = SALE lists sale and both-ways schemes, PURCHASE purchase and both-ways, BOTH only "
                    + "both-ways; state = CURRENT, UPCOMING, ENDED or OFF (today is the Asia/Kolkata day)." + RULES)
    @ApiResponse(responseCode = "200", description = "One page of schemes")
    @ApiResponse(responseCode = "400", description = "PRICING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    FreeQtySchemePage list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) SchemeUse use, @RequestParam(required = false) SchemeState state,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, use, state, page, size);
    }

    @Operation(summary = "One free-quantity scheme")
    @ApiResponse(responseCode = "200", description = "The scheme; ETag = the version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_SCHEME_NOT_FOUND (also another tenant's scheme)")
    @GetMapping("/{id}")
    ResponseEntity<FreeQtyScheme> get(@PathVariable UUID id) {
        FreeQtyScheme s = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Add a free-quantity scheme", description = "The medicine must be active." + RULES)
    @ApiResponse(responseCode = "201", description = "Added; ETag = the version")
    @ApiResponse(responseCode = "400", description = "PRICING_QTY_INVALID, PRICING_DATES_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "PRICING_SCHEME_OVERLAP")
    @ApiResponse(responseCode = "422", description = "PRICING_ITEM_INACTIVE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FreeQtyScheme> create(@Valid @RequestBody FreeQtySchemeCreateRequest r) {
        FreeQtyScheme s = service.create(new SchemeInput(r.itemId(), r.appliesTo(), r.buyQty(), r.freeQty(),
                r.validFrom(), r.validTo(), true, r.notes()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Change, switch off or switch on a free-quantity scheme",
            description = "If-Match = its version. The medicine can't change (add another scheme instead). Saving "
                    + "the same values keeps the version." + RULES)
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the version")
    @ApiResponse(responseCode = "400", description = "PRICING_QTY_INVALID, PRICING_DATES_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_SCHEME_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_SCHEME_OVERLAP")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FreeQtyScheme> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FreeQtySchemeUpdateRequest r) {
        FreeQtyScheme s = service.update(id, ifMatch, new SchemeInput(null, r.appliesTo(), r.buyQty(), r.freeQty(),
                r.validFrom(), r.validTo(), r.active(), r.notes()));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    /** Limits follow free_qty_scheme (V202612041600). */
    record FreeQtySchemeCreateRequest(@NotNull UUID itemId, @NotNull SchemeUse appliesTo,
            @NotNull @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String buyQty,
            @NotNull @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String freeQty,
            @NotNull LocalDate validFrom, LocalDate validTo, @Size(max = FreeQtyRules.NOTES_MAX) String notes) {
    }

    record FreeQtySchemeUpdateRequest(@NotNull SchemeUse appliesTo,
            @NotNull @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String buyQty,
            @NotNull @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String freeQty,
            @NotNull LocalDate validFrom, LocalDate validTo, @NotNull Boolean active,
            @Size(max = FreeQtyRules.NOTES_MAX) String notes) {
    }
}
