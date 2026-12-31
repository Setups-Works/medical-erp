package com.setupsworks.marunthagam.modules.payment.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.dto.request.BankAccountUpdateRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.NewBankAccountRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.BankAccountPageResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.BankAccountResponse;
import com.setupsworks.marunthagam.modules.payment.service.BankAccountService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The business's bank accounts (ADM-02). Permissions are checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/bank-accounts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Bank accounts", description = "The business's own bank accounts. The number is stored encrypted and only its last four digits come back.")
class BankAccountController {

    private static final String MANAGE = "payment.bank.manage";

    private final BankAccountService service;

    BankAccountController(BankAccountService service) {
        this.service = service;
    }

    @Operation(summary = "Bank accounts (page envelope)", description = "Active ones first, then by holder name.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission("payment.bank.view")
    BankAccountPageResponse listBankAccounts(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(page, size);
    }

    @Operation(summary = "Add a bank account", description = "The number is typed twice. For an IFSC in the directory "
            + "the bank and branch are filled from it; otherwise send bankName and branchName.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, PAYMENT_BANK_*")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PAYMENT_BANK_ACCOUNT_TAKEN")
    @ApiResponse(responseCode = "503", description = "PAYMENT_VAULT_NOT_CONFIGURED, PAYMENT_VAULT_DECRYPT_FAILED")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<BankAccountResponse> createBankAccount(@Valid @RequestBody NewBankAccountRequest r) {
        BankAccountResponse a = service.create(r);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }

    @Operation(summary = "Rename the holder or switch an account on or off",
            description = "If-Match: its version. The number and IFSC cannot change.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "404", description = "PAYMENT_BANK_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<BankAccountResponse> updateBankAccount(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BankAccountUpdateRequest r) {
        BankAccountResponse a = service.update(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }
}
