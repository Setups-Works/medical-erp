package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.dto.request.AdvanceTaxEstimateRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.AdvanceTaxPaymentRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.IncomeTaxOverviewResponse;
import com.setupsworks.marunthagam.modules.accounting.service.IncomeTaxService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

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

/** Income-tax overview (ACX-10). */
@RestController
@RequestMapping(path = "/api/v1/accounting/income-tax", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Income-tax overview", description = "Turnover and profit of the books in a tax year, and advance tax out of the business's own estimate.")
@RequiresPermission("accounting.incometax.view")
class IncomeTaxController {

    private final IncomeTaxService service;

    IncomeTaxController(IncomeTaxService service) {
        this.service = service;
    }

    @Operation(operationId = "getIncomeTaxOverview", summary = "Turnover, profit and the advance-tax schedule of a tax year", description = "Needs accounting.incometax.view. taxYear is the year it starts in (default: the current one); pan defaults to the main company's. 400 INCOME_TAX_YEAR_INVALID, 404 INCOME_TAX_PAN_NOT_FOUND.")
    @GetMapping
    IncomeTaxOverviewResponse get(@RequestParam(required = false) String pan, @RequestParam(required = false) Integer taxYear) {
        return service.get(pan, taxYear);
    }

    @Operation(operationId = "saveAdvanceTaxEstimate", summary = "Save the estimated income tax of a PAN's tax year", description = "Needs accounting.incometax.manage. If-Match = the estimate's version when one exists. 409 INCOME_TAX_CHANGED.")
    @RequiresPermission("accounting.incometax.manage")
    @PutMapping(path = "/estimate", consumes = MediaType.APPLICATION_JSON_VALUE)
    IncomeTaxOverviewResponse save(@Valid @RequestBody AdvanceTaxEstimateRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return service.saveEstimate(r, () -> Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "addAdvanceTaxPayment", summary = "Record advance tax paid", description = "Needs accounting.incometax.manage. A record for this page: it posts no voucher. 409 INCOME_TAX_PAYMENT_ID_USED.")
    @RequiresPermission("accounting.incometax.manage")
    @PostMapping(path = "/payments", consumes = MediaType.APPLICATION_JSON_VALUE)
    IncomeTaxOverviewResponse pay(@Valid @RequestBody AdvanceTaxPaymentRequest r) {
        return service.addPayment(r);
    }

    @Operation(operationId = "removeAdvanceTaxPayment", summary = "Remove a recorded payment", description = "Needs accounting.incometax.manage. Audited. 404 INCOME_TAX_PAYMENT_NOT_FOUND.")
    @RequiresPermission("accounting.incometax.manage")
    @DeleteMapping("/payments/{id}")
    IncomeTaxOverviewResponse remove(@PathVariable UUID id) {
        return service.removePayment(id);
    }
}
