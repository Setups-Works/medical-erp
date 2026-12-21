package com.setupsworks.meno.modules.reporting.web;

import java.time.LocalDate;

import com.setupsworks.meno.modules.reporting.service.PartyBalancesService;
import com.setupsworks.meno.modules.reporting.service.PartyBalancesService.Balances;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The finance ledgers (PTY-06): receivables and payables across all parties with ageing. */
@RestController
@RequestMapping(path = "/api/v1/finance/ledgers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party balances", description = "Who owes the business, and whom the business owes, with ageing.")
class PartyBalancesController {

    private final PartyBalancesService service;

    PartyBalancesController(PartyBalancesService service) {
        this.service = service;
    }

    @Operation(operationId = "getReceivables", summary = "Customers who owe the business, with ageing",
            description = "Needs party.outstanding.view. Each row equals the customer's own Outstanding page as of the same date. "
                    + "Largest balance first; overdueOnly keeps parties with something past due. Money is a decimal string.")
    @ApiResponse(responseCode = "200", description = "One page of customers with balance and ageing, and the totals")
    @ApiResponse(responseCode = "400", description = "PARTY_BALANCES_PAGE_INVALID, PARTY_LEDGER_ASOF_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/customers")
    Balances receivables(@RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(defaultValue = "false") boolean overdueOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.receivables(q, asOf, overdueOnly, page, size);
    }

    @Operation(operationId = "getPayables", summary = "Suppliers the business owes, with ageing",
            description = "Needs party.outstanding.view. Each row equals the supplier's own Outstanding page as of the same date.")
    @ApiResponse(responseCode = "200", description = "One page of suppliers with balance and ageing, and the totals")
    @ApiResponse(responseCode = "400", description = "PARTY_BALANCES_PAGE_INVALID, PARTY_LEDGER_ASOF_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/suppliers")
    Balances payables(@RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(defaultValue = "false") boolean overdueOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.payables(q, asOf, overdueOnly, page, size);
    }
}
