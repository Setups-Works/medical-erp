package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.request.CashEntryRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CashEntryListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CashEntryResponse;
import com.setupsworks.marunthagam.modules.accounting.service.CashEntryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Expenses and other income (ACC-05, ACX-02). */
@RestController
@RequestMapping(path = "/api/v1/accounting/cash-entries", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Accounting")
@RequiresPermission("accounting.books.view")
class CashEntryController {

    private final CashEntryService service;

    CashEntryController(CashEntryService service) {
        this.service = service;
    }

    @Operation(summary = "Expense or income entries of a period, with the ledgers to choose from")
    @ApiResponse(responseCode = "200", description = "The register; this month when no dates are given")
    @GetMapping
    CashEntryListResponse listCashEntries(@RequestParam String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(type, from, to);
    }

    @Operation(summary = "Record an expense or other income", description = "The client's id makes a replay return the first entry.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_ENTRY_ID_REUSED")
    @RequiresPermission("accounting.ledger.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    CashEntryResponse addCashEntry(@Valid @RequestBody CashEntryRequest r) {
        return service.add(r);
    }

    @Operation(summary = "Reverse an entry (a posted entry is never edited)")
    @ApiResponse(responseCode = "200", description = "Reversed")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_ENTRY_NOT_FOUND (also another business's)")
    @RequiresPermission("accounting.ledger.manage")
    @PostMapping("/{id}/reverse")
    CashEntryResponse reverseCashEntry(@PathVariable UUID id, @RequestParam String type) {
        return service.reverse(type, id);
    }
}
