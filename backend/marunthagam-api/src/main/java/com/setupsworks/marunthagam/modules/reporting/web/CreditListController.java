package com.setupsworks.marunthagam.modules.reporting.web;

import com.setupsworks.marunthagam.modules.reporting.service.CreditListService;
import com.setupsworks.marunthagam.modules.reporting.service.CreditListService.CreditList;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Credit limit list (PTY-07, {@code party.outstanding.view}): customers with limit, days, outstanding, available
 * credit, utilisation and status. Lives in reporting because it needs the outstanding; the changes (terms, overrides)
 * are in party under the same base path. Permission in the service; tenant from the token only.
 */
@RestController
@RequestMapping(path = "/api/v1/credit/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Credit limit list", description = "Customers with their credit limit, what they owe and how much credit is left.")
class CreditListController {

    private final CreditListService service;

    CreditListController(CreditListService service) {
        this.service = service;
    }

    @Operation(operationId = "listCustomerCredit", summary = "Customers with credit limit, outstanding and status",
            description = "Active customers and retailers (not merged), biggest share of the limit used first, then by "
                    + "name; a customer with no limit last. status = ALL (default), OK, NEAR_LIMIT, OVER_LIMIT, "
                    + "OVERDUE or NO_LIMIT; q matches name, code or phone. The summary counts follow q, not status. "
                    + "Outstanding is the ledger balance as of today (never below 0), after receipts. Money is a "
                    + "decimal string with 4 places; availableCredit is negative when over the limit.")
    @ApiResponse(responseCode = "200", description = "One page of customers, the summary and the bounds")
    @ApiResponse(responseCode = "400", description = "PARTY_CREDIT_STATUS_INVALID, PARTY_CREDIT_SEARCH_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    CreditList list(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(50) int size) {
        return service.list(q, status, page, size);
    }
}
