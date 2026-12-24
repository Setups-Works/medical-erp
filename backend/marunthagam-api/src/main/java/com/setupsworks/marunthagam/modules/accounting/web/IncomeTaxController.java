package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.IncomeTaxService;
import com.setupsworks.marunthagam.modules.accounting.service.IncomeTaxService.NewEstimate;
import com.setupsworks.marunthagam.modules.accounting.service.IncomeTaxService.NewPayment;
import com.setupsworks.marunthagam.modules.accounting.service.IncomeTaxService.Overview;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RestController;

/** Income-tax overview (ACX-10). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/accounting/income-tax", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Income-tax overview", description = "Turnover and profit of the books in a tax year, and advance tax out of the business's own estimate.")
class IncomeTaxController {

    static final String PAN = "^[A-Z]{5}[0-9]{4}[A-Z]$";
    static final String MONEY = "^\\d{1,14}(\\.\\d{1,2})?$";

    @Schema(name = "AdvanceTaxEstimateRequest", description = "taxDeducted: tax others deduct or collect (TDS, TCS) in the year")
    record EstimateRequest(@NotNull(message = "Choose a PAN.") @Pattern(regexp = PAN, message = "Choose a PAN.") String pan, @NotNull(message = "Choose a tax year from the list.") Integer taxYear,
            @NotNull(message = "Choose how the business pays tax.") @Pattern(regexp = "^(REGULAR|PRESUMPTIVE)$", message = "Choose how the business pays tax.") String scheme,
            @NotNull(message = "Enter an amount like 2500 or 2500.50.") @Pattern(regexp = MONEY, message = "Enter an amount like 2500 or 2500.50.") String estimatedTax,
            @Pattern(regexp = MONEY, message = "Enter an amount like 2500 or 2500.50.") String taxDeducted) {
    }

    @Schema(name = "AdvanceTaxPaymentRequest", description = "id: made by the client; sending the same payment again stores it once")
    record PaymentRequest(@NotNull(message = "The payment needs an id.") UUID id, @NotNull(message = "Choose a PAN.") @Pattern(regexp = PAN, message = "Choose a PAN.") String pan, @NotNull(message = "Choose a tax year from the list.") Integer taxYear,
            @NotNull(message = "Choose the date it was paid.") LocalDate paidOn, @NotNull(message = "Enter an amount above 0.") @Pattern(regexp = MONEY, message = "Enter an amount like 2500 or 2500.50.") String amount,
            @Pattern(regexp = "^[A-Za-z0-9/-]{0,40}$", message = "Use letters, digits, / and - only, up to 40.") String challanNo) {
    }

    private final IncomeTaxService service;

    IncomeTaxController(IncomeTaxService service) {
        this.service = service;
    }

    @Operation(operationId = "getIncomeTaxOverview", summary = "Turnover, profit and the advance-tax schedule of a tax year", description = "Needs accounting.incometax.view. taxYear is the year it starts in (default: the current one); pan defaults to the main company's. 400 INCOME_TAX_YEAR_INVALID, 404 INCOME_TAX_PAN_NOT_FOUND.")
    @GetMapping
    Overview get(@RequestParam(required = false) String pan, @RequestParam(required = false) Integer taxYear) {
        return service.get(pan, taxYear);
    }

    @Operation(operationId = "saveAdvanceTaxEstimate", summary = "Save the estimated income tax of a PAN's tax year", description = "Needs accounting.incometax.manage. If-Match = the estimate's version when one exists. 409 INCOME_TAX_CHANGED.")
    @PutMapping(path = "/estimate", consumes = MediaType.APPLICATION_JSON_VALUE)
    Overview save(@Valid @RequestBody EstimateRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return service.saveEstimate(new NewEstimate(r.pan(), r.taxYear(), r.scheme(), r.estimatedTax(), r.taxDeducted()), ifMatch);
    }

    @Operation(operationId = "addAdvanceTaxPayment", summary = "Record advance tax paid", description = "Needs accounting.incometax.manage. A record for this page: it posts no voucher. 409 INCOME_TAX_PAYMENT_ID_USED.")
    @PostMapping(path = "/payments", consumes = MediaType.APPLICATION_JSON_VALUE)
    Overview pay(@Valid @RequestBody PaymentRequest r) {
        return service.addPayment(new NewPayment(r.id(), r.pan(), r.taxYear(), r.paidOn(), r.amount(), r.challanNo()));
    }

    @Operation(operationId = "removeAdvanceTaxPayment", summary = "Remove a recorded payment", description = "Needs accounting.incometax.manage. Audited. 404 INCOME_TAX_PAYMENT_NOT_FOUND.")
    @DeleteMapping("/payments/{id}")
    Overview remove(@PathVariable UUID id) {
        return service.removePayment(id);
    }
}
