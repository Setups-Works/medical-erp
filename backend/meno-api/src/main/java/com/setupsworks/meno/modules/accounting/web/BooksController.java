package com.setupsworks.meno.modules.accounting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.modules.accounting.service.BooksService;
import com.setupsworks.meno.modules.accounting.service.BooksService.LedgerBook;
import com.setupsworks.meno.modules.accounting.service.BooksService.LedgerList;
import com.setupsworks.meno.modules.accounting.service.BooksService.LedgerView;
import com.setupsworks.meno.modules.accounting.service.BooksService.TrialBalance;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The books (ACC-03, ACC-06, ACC-08). Permissions in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Books", description = "Chart of accounts, general ledger and trial balance.")
class BooksController {

    record LedgerRequest(@Size(max = 20) String code, @NotBlank(message = "Enter the ledger's name.") @Size(max = 120) String name,
            @NotBlank(message = "Choose what kind of ledger this is.") @Size(max = 20) String kind, UUID groupId) {
    }

    private final BooksService service;

    BooksController(BooksService service) {
        this.service = service;
    }

    @Operation(summary = "The chart of accounts with each ledger's balance on a day")
    @ApiResponse(responseCode = "200", description = "Up to 1000 ledgers; balances are an amount and Dr or Cr")
    @GetMapping("/ledgers")
    LedgerList listLedgers(@RequestParam(required = false) String kind, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOn) {
        return service.ledgers(kind, q, asOn);
    }

    @Operation(summary = "Add a ledger of your own", description = "A blank code is made for you.")
    @ApiResponse(responseCode = "201", description = "Saved")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_LEDGER_NAME_TAKEN, ACCOUNTING_LEDGER_CODE_TAKEN")
    @PostMapping(path = "/ledgers", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LedgerView> addLedger(@Valid @RequestBody LedgerRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addLedger(r.code(), r.name(), r.kind(), r.groupId()));
    }

    @Operation(summary = "One ledger's entries between two dates, with the opening, a running balance and the closing")
    @ApiResponse(responseCode = "200", description = "Entries oldest first, up to 2000")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_LEDGER_NOT_FOUND (also another business's)")
    @GetMapping("/ledgers/{id}/entries")
    LedgerBook ledgerBook(@PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.book(id, from, to);
    }

    @Operation(operationId = "getCashBook", summary = "The cash book or the bank book, day by day",
            description = "Needs accounting.books.view. book is CASH or BANK; ledgerId narrows it to one ledger of that book. Each day shows its opening, receipts, payments and closing, with every entry and who it was with.")
    @ApiResponse(responseCode = "200", description = "Days that have entries, oldest first, up to 2000 entries")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_BOOK_INVALID, ACCOUNTING_RANGE_INVALID")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_LEDGER_NOT_FOUND (a ledger that is not part of this book, or another business's)")
    @GetMapping("/cash-book")
    BooksService.CashBook cashBook(@RequestParam(defaultValue = "CASH") String book, @RequestParam(required = false) UUID ledgerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.cashBook(book, ledgerId, from, to);
    }

    @Operation(operationId = "getVoucher", summary = "One voucher with all its lines (drill-down from a ledger entry)",
            description = "Needs accounting.books.view. sourceType / sourceId name the document that made the voucher (SALES_INVOICE, PURCHASE_INVOICE, SUPPLIER_PAYMENT, CUSTOMER_RECEIPT, PARTY_ADJUSTMENT, ...).")
    @ApiResponse(responseCode = "200", description = "The voucher")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_VOUCHER_NOT_FOUND (also another business's)")
    @GetMapping("/vouchers/{id}")
    BooksService.VoucherView voucher(@PathVariable UUID id) {
        return service.voucher(id);
    }

    @Operation(summary = "Trial balance on a day")
    @ApiResponse(responseCode = "200", description = "Ledgers the books have touched, Dr or Cr, and whether the sides agree")
    @GetMapping("/trial-balance")
    TrialBalance trialBalance(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOn) {
        return service.trialBalance(asOn);
    }
}
