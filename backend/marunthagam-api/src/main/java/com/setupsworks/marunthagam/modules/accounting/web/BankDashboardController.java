package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.BankDashboardService;
import com.setupsworks.marunthagam.modules.accounting.service.BankDashboardService.Dashboard;
import com.setupsworks.marunthagam.modules.accounting.service.BankDashboardService.EntryView;
import com.setupsworks.marunthagam.modules.accounting.service.BankDashboardService.Page;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The bank dashboard and the cleared marks (ACX-08). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Bank dashboard", description = "Bank balances, entries the bank has not cleared yet and cheque status.")
class BankDashboardController {

    @Schema(name = "BankEntryClearRequest")
    record ClearRequest(@NotEmpty @Size(max = 200) List<@NotNull UUID> entryIds, @NotNull LocalDate clearedOn) {
    }

    @Schema(name = "BankEntryUnclearRequest")
    record UnclearRequest(@NotEmpty @Size(max = 200) List<@NotNull UUID> entryIds) {
    }

    private final BankDashboardService service;

    BankDashboardController(BankDashboardService service) {
        this.service = service;
    }

    @Operation(operationId = "getBankDashboard", summary = "Bank balances, unreconciled entries and cheque status",
            description = "Needs accounting.books.view. Per bank ledger: the balance in the books, the balance of the opening and cleared entries only, and the entries not cleared yet, as on today. Cheques: issued and received ones not cleared, post-dated ones among the received.")
    @GetMapping("/bank-dashboard")
    Dashboard dashboard() {
        return service.dashboard();
    }

    @Operation(operationId = "listBankEntries", summary = "Bank entries by cleared state", description = "Needs accounting.books.view. cleared=false (default) lists the unreconciled entries, oldest first; true the cleared ones, latest first. ledgerId narrows to one bank ledger.")
    @GetMapping("/bank-entries")
    Page entries(@RequestParam(required = false) UUID ledgerId, @RequestParam(defaultValue = "false") boolean cleared, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.entries(ledgerId, cleared, page, size);
    }

    @Operation(operationId = "clearBankEntries", summary = "Mark bank entries as cleared by the bank",
            description = "Needs accounting.bankclear.manage. 1 to 200 entries; the day is not in the future (400 ACCOUNTING_CLEARED_ON_FUTURE) and not before an entry's date (400 ACCOUNTING_CLEARED_ON_BEFORE_ENTRY); an entry already cleared is 409 ACCOUNTING_ENTRY_ALREADY_CLEARED. All or none. Changes no voucher or balance.")
    @PostMapping(path = "/bank-entries/clear", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<EntryView> clear(@Valid @RequestBody ClearRequest in) {
        return service.clear(in.entryIds(), in.clearedOn());
    }

    @Operation(operationId = "unclearBankEntries", summary = "Take the cleared mark back", description = "Needs accounting.bankclear.manage. All or none; an entry that is not cleared is 409 ACCOUNTING_ENTRY_NOT_CLEARED.")
    @PostMapping(path = "/bank-entries/unclear", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<EntryView> unclear(@Valid @RequestBody UnclearRequest in) {
        return service.unclear(in.entryIds());
    }
}
