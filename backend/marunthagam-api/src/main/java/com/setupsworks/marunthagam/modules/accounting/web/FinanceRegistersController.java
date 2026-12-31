package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.request.FixedAssetRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.LoanRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.TaxDeductionRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.TaxSectionRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.FixedAssetResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LoanResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TaxDeductionResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TaxSectionResponse;
import com.setupsworks.marunthagam.modules.accounting.service.FixedAssetService;
import com.setupsworks.marunthagam.modules.accounting.service.LoanService;
import com.setupsworks.marunthagam.modules.accounting.service.TaxSectionService;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** TDS / TCS sections, fixed assets and loans. Every answer is a register, so a change needs the view permission too. */
@RestController
@RequestMapping(path = "/api/v1/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Finance registers", description = "TDS and TCS sections, fixed assets and loans.")
@RequiresPermission(FinanceRegistersController.VIEW)
class FinanceRegistersController {

    static final String VIEW = "accounting.books.view";
    private static final String MANAGE = "accounting.journal.manage";

    private final TaxSectionService tax;
    private final FixedAssetService assets;
    private final LoanService loans;
    private final PermissionChecker permissions;

    FinanceRegistersController(TaxSectionService tax, FixedAssetService assets, LoanService loans,
            PermissionChecker permissions) {
        this.tax = tax;
        this.assets = assets;
        this.loans = loans;
        this.permissions = permissions;
    }

    @Operation(operationId = "listTaxSections", summary = "TDS and TCS sections")
    @GetMapping("/tax-sections")
    List<TaxSectionResponse> sections() {
        return tax.sections();
    }

    @Operation(operationId = "addTaxSection", summary = "Add a section and its rate from a date")
    @RequiresPermission(MANAGE)
    @PostMapping(path = "/tax-sections", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<TaxSectionResponse> addSection(@RequestBody TaxSectionRequest in) {
        permissions.require(VIEW);
        return tax.addSection(in);
    }

    @Operation(operationId = "listTaxDeductions", summary = "Latest TDS and TCS deductions")
    @GetMapping("/tax-deductions")
    List<TaxDeductionResponse> deductions() {
        return tax.deductions();
    }

    @Operation(operationId = "addTaxDeduction", summary = "Work out and post a deduction")
    @RequiresPermission(MANAGE)
    @PostMapping(path = "/tax-deductions", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<TaxDeductionResponse> deduct(@RequestBody TaxDeductionRequest in) {
        permissions.require(VIEW);
        return tax.deduct(in);
    }

    @Operation(operationId = "listFixedAssets", summary = "Fixed assets with their depreciation schedules")
    @GetMapping("/assets")
    List<FixedAssetResponse> assets() {
        return assets.list();
    }

    @Operation(operationId = "addFixedAsset", summary = "Add an asset and post its purchase")
    @RequiresPermission(MANAGE)
    @PostMapping(path = "/assets", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<FixedAssetResponse> addAsset(@RequestBody FixedAssetRequest in) {
        permissions.require(VIEW);
        return assets.add(in);
    }

    @Operation(operationId = "bookDepreciation", summary = "Book one financial year's depreciation")
    @RequiresPermission(MANAGE)
    @PostMapping("/assets/{id}/depreciation/{fyYear}")
    List<FixedAssetResponse> depreciate(@PathVariable UUID id, @PathVariable int fyYear) {
        permissions.require(VIEW);
        return assets.depreciate(id, fyYear);
    }

    @Operation(operationId = "listLoans", summary = "Loans with their instalment schedules")
    @GetMapping("/loans")
    List<LoanResponse> loans() {
        return loans.list();
    }

    @Operation(operationId = "addLoan", summary = "Add a loan and post the money received")
    @RequiresPermission(MANAGE)
    @PostMapping(path = "/loans", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<LoanResponse> addLoan(@RequestBody LoanRequest in) {
        permissions.require(VIEW);
        return loans.add(in);
    }

    @Operation(operationId = "payLoanInstalment", summary = "Pay the next instalment")
    @RequiresPermission(MANAGE)
    @PostMapping("/loans/{id}/instalments/{number}")
    List<LoanResponse> pay(@PathVariable UUID id, @PathVariable int number) {
        permissions.require(VIEW);
        return loans.pay(id, number);
    }
}
