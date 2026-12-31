package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.accounting.dto.response.DayBookResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.FinalAccountsResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.MoneyBookResponse;
import com.setupsworks.marunthagam.modules.accounting.service.BooksReportService;
import com.setupsworks.marunthagam.modules.accounting.service.FinalAccountsService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The cash book, bank book and day book (ACC-06). */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Books of account", description = "Cash book, bank book and day book.")
@RequiresPermission("accounting.books.view")
class BooksReportController {

    private final BooksReportService service;
    private final FinalAccountsService finalAccounts;

    BooksReportController(BooksReportService service, FinalAccountsService finalAccounts) {
        this.service = service;
        this.finalAccounts = finalAccounts;
    }

    @Operation(operationId = "getCashBook", summary = "The cash book: every cash ledger's receipts and payments with a running balance",
            description = "Needs accounting.books.view. Ledgers under the Cash-in-hand group. From defaults to the first of the month of To, To to today; at most ten years; up to 2000 entries (truncated says when more were left out).")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_RANGE_INVALID")
    @GetMapping("/cash-book")
    MoneyBookResponse cash(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.cashBook(from, to);
    }

    @Operation(operationId = "getBankBook", summary = "The bank book: every bank ledger's receipts and payments with a running balance",
            description = "Needs accounting.books.view. Ledgers under the Bank accounts group. Same period rules as the cash book.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_RANGE_INVALID")
    @GetMapping("/bank-book")
    MoneyBookResponse bank(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.bankBook(from, to);
    }

    @Operation(operationId = "getDayBook", summary = "The day book: every voucher in a period",
            description = "Needs accounting.books.view. Oldest first; type narrows to one voucher type; `types` lists the types the business has; totalAmount is the sum of the filtered vouchers.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_RANGE_INVALID, ACCOUNTING_VOUCHER_TYPE_INVALID")
    @GetMapping("/day-book")
    DayBookResponse day(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String type, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.dayBook(from, to, type, page, size);
    }

    @Operation(operationId = "getFinalAccounts", summary = "Final accounts: trading account, profit and loss account, balance sheet and the group register for a period",
            description = "Needs accounting.books.view. from defaults to the start of the Indian financial year of `to`, to to today (400 FINAL_ACCOUNTS_RANGE_INVALID / _TOO_LARGE). Stock comes from the stock movements at landed cost. Money is a decimal string.")
    @GetMapping("/final-accounts")
    FinalAccountsResponse finalAccounts(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return finalAccounts.get(from, to);
    }
}
