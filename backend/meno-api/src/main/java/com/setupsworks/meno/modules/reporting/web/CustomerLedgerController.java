package com.setupsworks.meno.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.modules.reporting.service.CustomerLedgerService;
import com.setupsworks.meno.modules.reporting.service.CustomerLedgerService.CustomerLedger;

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
 * Customer ledger (PTY-06, {@code party.ledger.view}). Lives in reporting because it reads sales and returns documents
 * and party may not depend on them. Permission is checked in the service; tenant from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer ledger", description = "What is owed by one customer: posted sales invoices and credit notes.")
class CustomerLedgerController {

    private final CustomerLedgerService service;

    CustomerLedgerController(CustomerLedgerService service) {
        this.service = service;
    }

    @Operation(operationId = "getCustomerLedger", summary = "A customer's ledger: entries with a running balance and totals",
            description = "Posted sales invoices (debit) and posted credit notes (credit), oldest first, with the "
                    + "running balance (what the customer owes the business). Drafts, cancelled documents, credit notes "
                    + "settled by refund and walk-in bills (no customer) are neither listed nor counted. Receipts from "
                    + "customers are not recorded yet, so the balance is before receipts. from / to are inclusive dates "
                    + "on the document date (at most meno.party.ledger.max-range-days apart); totals and the closing "
                    + "balance cover that period; the opening balance carries everything before from. branchId narrows "
                    + "to one branch (the customer's own opening balance is then left out). A customer merged into "
                    + "another answers 200 with mergedIntoId and no entries. Money is a decimal string with 4 places.")
    @ApiResponse(responseCode = "200", description = "The customer, one page of entries and totals")
    @ApiResponse(responseCode = "400", description = "PARTY_LEDGER_RANGE_INVALID, PARTY_LEDGER_RANGE_TOO_LONG, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also a supplier or doctor, or another tenant's customer)")
    @GetMapping("/{customerId}/ledger")
    CustomerLedger ledger(@PathVariable UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.ledger(customerId, from, to, branchId, page, size);
    }
}
