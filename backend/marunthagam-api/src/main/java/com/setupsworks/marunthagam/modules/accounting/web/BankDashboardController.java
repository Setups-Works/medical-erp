package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.request.BankEntryClearRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.BankEntryUnclearRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankDashboardResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankEntryPageResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankEntryResponse;
import com.setupsworks.marunthagam.modules.accounting.service.BankDashboardService;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The bank dashboard and the cleared marks (ACX-08). */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Bank dashboard", description = "Bank balances, entries the bank has not cleared yet and cheque status.")
@RequiresPermission(BankDashboardController.VIEW)
class BankDashboardController {

    static final String VIEW = "accounting.books.view";
    private static final String MANAGE = "accounting.bankclear.manage";

    private final BankDashboardService service;
    private final PermissionChecker permissions;

    BankDashboardController(BankDashboardService service, PermissionChecker permissions) {
        this.service = service;
        this.permissions = permissions;
    }

    @Operation(operationId = "getBankDashboard", summary = "Bank balances, unreconciled entries and cheque status",
            description = "Needs accounting.books.view. Per bank ledger: the balance in the books, the balance of the opening and cleared entries only, and the entries not cleared yet, as on today. Cheques: issued and received ones not cleared, post-dated ones among the received.")
    @GetMapping("/bank-dashboard")
    BankDashboardResponse dashboard() {
        return service.dashboard();
    }

    @Operation(operationId = "listBankEntries", summary = "Bank entries by cleared state", description = "Needs accounting.books.view. cleared=false (default) lists the unreconciled entries, oldest first; true the cleared ones, latest first. ledgerId narrows to one bank ledger.")
    @GetMapping("/bank-entries")
    BankEntryPageResponse entries(@RequestParam(required = false) UUID ledgerId, @RequestParam(defaultValue = "false") boolean cleared, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.entries(ledgerId, cleared, page, size);
    }

    @Operation(operationId = "clearBankEntries", summary = "Mark bank entries as cleared by the bank",
            description = "Needs accounting.bankclear.manage. 1 to 200 entries; the day is not in the future (400 ACCOUNTING_CLEARED_ON_FUTURE) and not before an entry's date (400 ACCOUNTING_CLEARED_ON_BEFORE_ENTRY); an entry already cleared is 409 ACCOUNTING_ENTRY_ALREADY_CLEARED. All or none. Changes no voucher or balance.")
    @RequiresPermission(MANAGE)
    @PostMapping(path = "/bank-entries/clear", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<BankEntryResponse> clear(@Valid @RequestBody BankEntryClearRequest in) {
        permissions.require(VIEW); // the answer shows entries of the books, so marking needs both
        return service.clear(in);
    }

    @Operation(operationId = "unclearBankEntries", summary = "Take the cleared mark back", description = "Needs accounting.bankclear.manage. All or none; an entry that is not cleared is 409 ACCOUNTING_ENTRY_NOT_CLEARED.")
    @RequiresPermission(MANAGE)
    @PostMapping(path = "/bank-entries/unclear", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<BankEntryResponse> unclear(@Valid @RequestBody BankEntryUnclearRequest in) {
        permissions.require(VIEW);
        return service.unclear(in.entryIds());
    }
}
