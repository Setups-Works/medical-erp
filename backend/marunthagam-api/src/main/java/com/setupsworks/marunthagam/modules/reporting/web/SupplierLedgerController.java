package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.SupplierLedgerService;
import com.setupsworks.marunthagam.modules.reporting.service.SupplierLedgerService.SupplierLedger;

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
 * Supplier ledger (PTY-06, {@code party.ledger.view}). Lives in reporting because it reads purchase and returns
 * documents and party may not depend on them. Permission is checked in the service; tenant from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/suppliers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Supplier ledger", description = "What is owed to one supplier: posted purchase invoices and debit notes.")
class SupplierLedgerController {

    private final SupplierLedgerService service;

    SupplierLedgerController(SupplierLedgerService service) {
        this.service = service;
    }

    @Operation(operationId = "getSupplierLedger", summary = "A supplier's ledger: entries with a running balance, totals and ageing",
            description = "Posted purchase invoices (credit) and posted debit notes (debit), oldest first, with the "
                    + "running balance (what is owed to the supplier). Drafts, reversed invoices and cancelled debit "
                    + "notes are neither listed nor counted. Payments are not recorded yet, so the outstanding is "
                    + "before payments. from / to are inclusive dates on the document date (at most "
                    + "meno.party.ledger.max-range-days apart); totals and the closing balance cover that period; the "
                    + "opening balance carries everything before from. branchId narrows to one branch (the supplier's "
                    + "own opening balance is then left out). Ageing covers everything up to asOf (default today, "
                    + "India time), whatever from / to say. Money is a decimal string with 4 places.")
    @ApiResponse(responseCode = "200", description = "The supplier, one page of entries, totals and ageing")
    @ApiResponse(responseCode = "400", description = "PARTY_LEDGER_RANGE_INVALID, PARTY_LEDGER_RANGE_TOO_LONG, PARTY_LEDGER_ASOF_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also another tenant's supplier)")
    @GetMapping("/{supplierId}/ledger")
    SupplierLedger ledger(@PathVariable UUID supplierId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.ledger(supplierId, from, to, branchId, asOf, page, size);
    }
}
