package com.setupsworks.marunthagam.modules.taxation.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.RateChangeRules;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.service.RateChangeService;
import com.setupsworks.marunthagam.modules.taxation.service.RateChangeService.ChangeInput;
import com.setupsworks.marunthagam.modules.taxation.service.RateChangeService.RateChange;
import com.setupsworks.marunthagam.modules.taxation.service.RateChangeService.RateChangePage;
import com.setupsworks.marunthagam.modules.taxation.service.RateChangeService.RateChangePreview;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GST rate changes (/gst/rate-changes, GST-15). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/gst/rate-changes", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "GST rate changes", description = "Change the GST rate of several HSN codes from one date, with an impact report.")
class RateChangeController {

    private static final String RULES = " RULES (the builder's; R-50 is CA to confirm): the change date is today "
            + "(Asia/Kolkata) or later; 1 to 200 HSN codes, each once; the rate is one of the business's own, valid on "
            + "that date. Per HSN: CHANGE (its rate ends the day before), NEW (no rate yet), SAME (already this rate) or "
            + "LATER_RATE (a rate starts on or after the date); only CHANGE and NEW can be applied. The impact counts "
            + "active medicines whose HSN begins with the code, their stock on hand at cost and open (draft or issued) "
            + "purchase orders; nothing is re-priced and no MRP changes. Amounts are decimal text.";

    private final RateChangeService service;

    RateChangeController(RateChangeService service) {
        this.service = service;
    }

    @Operation(summary = "GST rate changes applied so far (page envelope)",
            description = "Newest change date first. hsn = 2 to 8 digits: changes that touched an HSN containing them.")
    @ApiResponse(responseCode = "200", description = "One page of changes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    RateChangePage listRateChanges(
            @RequestParam(required = false) @Pattern(regexp = "^[0-9]{2,8}$", message = "Enter at least 2 digits.") String hsn,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(hsn, page, size);
    }

    @Operation(summary = "One GST rate change with its before / after report",
            description = "The figures are as they were when the change was applied.")
    @ApiResponse(responseCode = "200", description = "The change and its lines")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TAX_CHANGE_NOT_FOUND (also another tenant's change)")
    @GetMapping("/{id}")
    RateChange getRateChange(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(summary = "Preview a GST rate change", description = "Saves nothing." + RULES)
    @ApiResponse(responseCode = "200", description = "Each HSN's status and impact, and the totals")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TAX_CHANGE_HSN_DUPLICATE, "
            + "TAX_CHANGE_DATE_PAST, TAX_RATE_NOT_FOUND")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TAX_RATE_PERIOD_MISMATCH")
    @PostMapping(path = "/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    RateChangePreview previewRateChange(@Valid @RequestBody RateChangeRequest r) {
        return service.preview(r.input());
    }

    @Operation(summary = "Apply a GST rate change",
            description = "Ends each HSN's rate the day before and adds the new one, in one transaction, and saves the "
                    + "report. A replay finds the HSNs already at the new rate (409)." + RULES)
    @ApiResponse(responseCode = "201", description = "Applied; the saved change")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TAX_CHANGE_HSN_DUPLICATE, "
            + "TAX_CHANGE_DATE_PAST, TAX_RATE_NOT_FOUND")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TAX_CHANGE_NOT_APPLICABLE (property hsns), TAX_RATE_PERIOD_MISMATCH, "
            + "TAX_HSN_OVERLAP")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RateChange> applyRateChange(@Valid @RequestBody RateChangeRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.apply(r.input()));
    }

    /** Limits follow hsn_rate_change (V202612051000). HSNs are trimmed by the service. */
    record RateChangeRequest(
            @NotNull @Size(min = 1, max = RateChangeRules.MAX_HSNS, message = "Choose 1 to 200 HSN codes.")
            List<@NotNull @Pattern(regexp = "\\s*" + "[0-9]{4}([0-9]{2}){0,2}" + "\\s*", message = TaxRules.HSN_MESSAGE) String> hsns,
            @NotNull UUID taxRateId,
            @NotNull LocalDate effectiveFrom,
            @Size(max = RateChangeRules.NOTES_MAX, message = "Keep notes to 200 characters.") String notes) {

        ChangeInput input() {
            return new ChangeInput(hsns, taxRateId, effectiveFrom, notes);
        }
    }
}
