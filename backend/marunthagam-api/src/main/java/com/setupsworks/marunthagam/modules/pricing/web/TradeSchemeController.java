package com.setupsworks.marunthagam.modules.pricing.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService.BillLine;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService.EvaluateInput;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService.SchemeEvaluation;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService.SchemeInput;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService.TradeScheme;
import com.setupsworks.marunthagam.modules.pricing.service.TradeSchemeService.TradeSchemePage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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

/** Trade schemes (PRC-05, PRC-10, WHS-08). Permissions are checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/trade-schemes", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Trade schemes", description = "Scheme % per medicine, spend-based schemes (percentage or free goods) and "
        + "retailer-wise / item-wise overrides.")
class TradeSchemeController {

    private static final String RULES = " RULES (the builder's, Prakalya to confirm): ITEM_PERCENT = scheme % on one "
            + "medicine; VALUE_PERCENT = spend at least minSpend (on one medicine or the whole bill) and get a %; "
            + "VALUE_FREE_GOODS = spend at least minSpend and get freeQty of a medicine, once per bill. A retailer-wise "
            + "scheme replaces the general one (most specific wins: retailer + medicine, retailer, medicine, "
            + "general); the highest threshold reached wins within it. No two active schemes of the same kind, "
            + "medicine, retailer and threshold may overlap in dates. Percentages and amounts are decimal text.";

    private final TradeSchemeService service;

    TradeSchemeController(TradeSchemeService service) {
        this.service = service;
    }

    @Operation(summary = "Trade schemes (page envelope)",
            description = "By name. q searches scheme, medicine and retailer names (2+ characters); kind, state "
                    + "(CURRENT, UPCOMING, ENDED or OFF; today is the Asia/Kolkata day) and partyId (retailer-wise "
                    + "schemes of one retailer) narrow it." + RULES)
    @ApiResponse(responseCode = "200", description = "One page of schemes")
    @ApiResponse(responseCode = "400", description = "PRICING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    TradeSchemePage list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) TradeSchemeKind kind, @RequestParam(required = false) SchemeState state,
            @RequestParam(required = false) UUID partyId, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, kind, state, partyId, page, size);
    }

    @Operation(summary = "One trade scheme")
    @ApiResponse(responseCode = "200", description = "The scheme; ETag = the version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_SCHEME_NOT_FOUND (also another tenant's scheme)")
    @GetMapping("/{id}")
    ResponseEntity<TradeScheme> get(@PathVariable UUID id) {
        TradeScheme s = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Add a trade scheme", description = "Medicines and the retailer must be active." + RULES)
    @ApiResponse(responseCode = "201", description = "Added; ETag = the version")
    @ApiResponse(responseCode = "400", description = "PRICING_SCHEME_NAME_INVALID, PRICING_DISCOUNT_INVALID, "
            + "PRICING_AMOUNT_INVALID, PRICING_QTY_INVALID, PRICING_DATES_INVALID, PRICING_SCHEME_SHAPE_INVALID, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_ITEM_NOT_FOUND, PRICING_PARTY_NOT_FOUND (also another "
            + "tenant's)")
    @ApiResponse(responseCode = "409", description = "PRICING_SCHEME_OVERLAP")
    @ApiResponse(responseCode = "422", description = "PRICING_ITEM_INACTIVE, PRICING_PARTY_INACTIVE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TradeScheme> create(@Valid @RequestBody TradeSchemeCreateRequest r) {
        TradeScheme s = service.create(new SchemeInput(r.name(), r.kind(), r.itemId(), r.partyId(), r.minSpend(),
                r.discountPct(), r.freeItemId(), r.freeQty(), r.validFrom(), r.validTo(), true, r.notes()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Change, switch off or switch on a trade scheme",
            description = "If-Match = its version. The kind, medicine and retailer can't change (add another scheme "
                    + "instead). Saving the same values keeps the version." + RULES)
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the version")
    @ApiResponse(responseCode = "400", description = "Same codes as adding, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_SCHEME_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_SCHEME_OVERLAP")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TradeScheme> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody TradeSchemeUpdateRequest r) {
        TradeScheme s = service.update(id, ifMatch, new SchemeInput(r.name(), null, null, null, r.minSpend(),
                r.discountPct(), r.freeItemId(), r.freeQty(), r.validFrom(), r.validTo(), r.active(), r.notes()));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Which schemes would apply to a bill",
            description = "Nothing is saved. Give the bill's lines (medicine + value before scheme discounts and "
                    + "GST), optionally the retailer and the bill date (default today, Asia/Kolkata). The answer "
                    + "names the scheme % per line, the bill's value discount or free goods, whether each is "
                    + "retailer-wise, the tenant's discount order (pricing.discount_order) and the retailer's own "
                    + "trade and cash discount defaults." + RULES)
    @ApiResponse(responseCode = "200", description = "What applies")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_PARTY_NOT_FOUND (also another tenant's retailer)")
    @PostMapping(path = "/evaluate", consumes = MediaType.APPLICATION_JSON_VALUE)
    SchemeEvaluation evaluate(@Valid @RequestBody SchemeEvaluateRequest r) {
        return service.evaluate(new EvaluateInput(r.partyId(), r.date(),
                r.lines().stream().map(l -> new BillLine(l.itemId(), l.amount())).toList()));
    }

    /** Limits follow trade_scheme (V202612183400). */
    record TradeSchemeCreateRequest(@NotBlank @Size(max = TradeSchemeRules.NAME_MAX) String name,
            @NotNull TradeSchemeKind kind, UUID itemId, UUID partyId,
            @Pattern(regexp = TradeSchemeRules.AMOUNT_PATTERN, message = TradeSchemeRules.AMOUNT_MESSAGE) String minSpend,
            @Pattern(regexp = TradeSchemeRules.PCT_PATTERN, message = TradeSchemeRules.PCT_MESSAGE) String discountPct,
            UUID freeItemId,
            @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String freeQty,
            @NotNull LocalDate validFrom, LocalDate validTo,
            @Size(max = TradeSchemeRules.NOTES_MAX) String notes) {
    }

    record TradeSchemeUpdateRequest(@NotBlank @Size(max = TradeSchemeRules.NAME_MAX) String name,
            @Pattern(regexp = TradeSchemeRules.AMOUNT_PATTERN, message = TradeSchemeRules.AMOUNT_MESSAGE) String minSpend,
            @Pattern(regexp = TradeSchemeRules.PCT_PATTERN, message = TradeSchemeRules.PCT_MESSAGE) String discountPct,
            UUID freeItemId,
            @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String freeQty,
            @NotNull LocalDate validFrom, LocalDate validTo, @NotNull Boolean active,
            @Size(max = TradeSchemeRules.NOTES_MAX) String notes) {
    }

    record SchemeEvaluateLine(@NotNull UUID itemId,
            @NotNull @Pattern(regexp = TradeSchemeRules.AMOUNT_PATTERN, message = "Enter an amount, with up to 2 decimals.") String amount) {
    }

    record SchemeEvaluateRequest(UUID partyId, LocalDate date, @NotEmpty @Size(max = 200) List<@Valid SchemeEvaluateLine> lines) {
    }
}
