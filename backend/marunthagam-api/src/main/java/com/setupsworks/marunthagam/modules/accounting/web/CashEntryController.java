package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.CashEntryService;
import com.setupsworks.marunthagam.modules.accounting.service.CashEntryService.CashEntry;
import com.setupsworks.marunthagam.modules.accounting.service.CashEntryService.CashEntryList;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/accounting/cash-entries", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Accounting")
class CashEntryController {

    record CashEntryRequest(@NotNull UUID id, @NotBlank String type,
            @NotNull(message = "Enter the date.") @PastOrPresent(message = "Enter a date that is not in the future.") LocalDate date,
            @NotNull(message = "Choose a ledger.") UUID accountId,
            @NotNull(message = "Choose a cash or bank ledger.") UUID moneyId,
            @NotBlank(message = "Enter an amount.") @Size(max = 16) String amount, @Size(max = 200) String narration) {
    }

    private final CashEntryService service;

    CashEntryController(CashEntryService service) {
        this.service = service;
    }

    @Operation(summary = "Expense or income entries of a period, with the ledgers to choose from")
    @ApiResponse(responseCode = "200", description = "The register; this month when no dates are given")
    @GetMapping
    CashEntryList listCashEntries(@RequestParam String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.list(type, from, to);
    }

    @Operation(summary = "Record an expense or other income", description = "The client's id makes a replay return the first entry.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_ENTRY_ID_REUSED")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    CashEntry addCashEntry(@Valid @RequestBody CashEntryRequest r) {
        return service.add(r.type(), r.id(), r.date(), r.accountId(), r.moneyId(), r.amount(), r.narration());
    }

    @Operation(summary = "Reverse an entry (a posted entry is never edited)")
    @ApiResponse(responseCode = "200", description = "Reversed")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_ENTRY_NOT_FOUND (also another business's)")
    @PostMapping("/{id}/reverse")
    CashEntry reverseCashEntry(@PathVariable UUID id, @RequestParam String type) {
        return service.reverse(type, id);
    }
}
