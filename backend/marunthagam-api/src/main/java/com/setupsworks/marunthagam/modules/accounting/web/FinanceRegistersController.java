package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.accounting.service.FixedAssetService;
import com.setupsworks.marunthagam.modules.accounting.service.LoanService;
import com.setupsworks.marunthagam.modules.accounting.service.TaxSectionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** TDS / TCS sections, fixed assets and loans. Permissions are checked in the services; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Finance registers", description = "TDS and TCS sections, fixed assets and loans.")
class FinanceRegistersController {

    private final TaxSectionService tax;
    private final FixedAssetService assets;
    private final LoanService loans;

    FinanceRegistersController(TaxSectionService tax, FixedAssetService assets, LoanService loans) {
        this.tax = tax;
        this.assets = assets;
        this.loans = loans;
    }

    @Operation(operationId = "listTaxSections", summary = "TDS and TCS sections")
    @GetMapping("/tax-sections")
    List<TaxSectionService.Section> sections() {
        return tax.sections();
    }

    @Operation(operationId = "addTaxSection", summary = "Add a section and its rate from a date")
    @PostMapping(path = "/tax-sections", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<TaxSectionService.Section> addSection(@RequestBody TaxSectionService.SectionInput in) {
        return tax.addSection(in);
    }

    @Operation(operationId = "listTaxDeductions", summary = "Latest TDS and TCS deductions")
    @GetMapping("/tax-deductions")
    List<TaxSectionService.Deduction> deductions() {
        return tax.deductions();
    }

    @Operation(operationId = "addTaxDeduction", summary = "Work out and post a deduction")
    @PostMapping(path = "/tax-deductions", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<TaxSectionService.Deduction> deduct(@RequestBody TaxSectionService.DeductionInput in) {
        return tax.deduct(in);
    }

    @Operation(operationId = "listFixedAssets", summary = "Fixed assets with their depreciation schedules")
    @GetMapping("/assets")
    List<FixedAssetService.Asset> assets() {
        return assets.list();
    }

    @Operation(operationId = "addFixedAsset", summary = "Add an asset and post its purchase")
    @PostMapping(path = "/assets", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<FixedAssetService.Asset> addAsset(@RequestBody FixedAssetService.Input in) {
        return assets.add(in);
    }

    @Operation(operationId = "bookDepreciation", summary = "Book one financial year's depreciation")
    @PostMapping("/assets/{id}/depreciation/{fyYear}")
    List<FixedAssetService.Asset> depreciate(@PathVariable UUID id, @PathVariable int fyYear) {
        return assets.depreciate(id, fyYear);
    }

    @Operation(operationId = "listLoans", summary = "Loans with their instalment schedules")
    @GetMapping("/loans")
    List<LoanService.Loan> loans() {
        return loans.list();
    }

    @Operation(operationId = "addLoan", summary = "Add a loan and post the money received")
    @PostMapping(path = "/loans", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<LoanService.Loan> addLoan(@RequestBody LoanService.Input in) {
        return loans.add(in);
    }

    @Operation(operationId = "payLoanInstalment", summary = "Pay the next instalment")
    @PostMapping("/loans/{id}/instalments/{number}")
    List<LoanService.Loan> pay(@PathVariable UUID id, @PathVariable int number) {
        return loans.pay(id, number);
    }
}
