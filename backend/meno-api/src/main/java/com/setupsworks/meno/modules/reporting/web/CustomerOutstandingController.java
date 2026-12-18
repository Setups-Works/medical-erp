package com.setupsworks.meno.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.modules.reporting.service.CustomerOutstandingService;
import com.setupsworks.meno.modules.reporting.service.CustomerOutstandingService.CustomerOutstanding;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer outstanding (PTY-06 + ACC-09, {@code party.outstanding.view}): the open invoices of one customer and their
 * age. Lives in reporting beside the customer ledger and reads the same sources. Permission is checked in the service;
 * tenant from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer outstanding", description = "Which invoices of one customer are still open, and how old they are.")
class CustomerOutstandingController {

    private final CustomerOutstandingService service;

    CustomerOutstandingController(CustomerOutstandingService service) {
        this.service = service;
    }

    @Operation(operationId = "getCustomerOutstanding", summary = "A customer's open invoices with their age, totals and ageing",
            description = "Posted sales invoices still open after posted credit notes are applied to the oldest invoices "
                    + "first, ordered by due date (oldest first), then invoice number. Due date = invoice date + the "
                    + "customer's credit days (the invoice date when none is recorded). Drafts, cancelled documents, "
                    + "credit notes settled by refund and walk-in bills (no customer) are neither listed nor counted. "
                    + "Receipts from customers are not recorded yet, so the outstanding is before receipts. Only "
                    + "documents dated up to asOf (default today, India time, never in the future) count. branchId "
                    + "narrows to one branch (the customer's own opening balance is then left out). Totals and ageing "
                    + "cover every open invoice; page / size only page the invoice list. A customer merged into another "
                    + "answers 200 with mergedIntoId and no invoices. Money is a decimal string with 4 places, never "
                    + "negative: a side field says DR or CR.")
    @ApiResponse(responseCode = "200", description = "The customer, one page of open invoices, totals and ageing")
    @ApiResponse(responseCode = "400", description = "PARTY_LEDGER_ASOF_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also a supplier or doctor, or another tenant's customer)")
    @GetMapping("/{customerId}/outstanding")
    CustomerOutstanding outstanding(@PathVariable UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.outstanding(customerId, asOf, branchId, page, size);
    }
}
