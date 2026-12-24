package com.setupsworks.marunthagam.modules.payment.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.service.BankAccountService;
import com.setupsworks.marunthagam.modules.payment.service.BankAccountService.BankAccount;
import com.setupsworks.marunthagam.modules.payment.service.BankAccountService.BankAccountPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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

/** The business's bank accounts (ADM-02). Permissions are checked in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/bank-accounts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Bank accounts", description = "The business's own bank accounts. The number is stored encrypted and only its last four digits come back.")
class BankAccountController {

    private final BankAccountService service;

    BankAccountController(BankAccountService service) {
        this.service = service;
    }

    @Operation(summary = "Bank accounts (page envelope)", description = "Active ones first, then by holder name.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BankAccountPage listBankAccounts(@RequestParam(defaultValue = "0") @Min(0) int page,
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
    ResponseEntity<BankAccount> createBankAccount(@Valid @RequestBody NewBankAccountRequest r) {
        BankAccount a = service.create(new BankAccountService.NewAccount(r.holderName(), r.ifsc(), r.bankName(),
                r.branchName(), r.accountNumber(), r.confirmAccountNumber()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }

    @Operation(summary = "Rename the holder or switch an account on or off",
            description = "If-Match: its version. The number and IFSC cannot change.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "404", description = "PAYMENT_BANK_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BankAccount> updateBankAccount(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BankAccountUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        BankAccount a = service.update(id, r.holderName(), r.active(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(a.version())).body(a);
    }

    /** Limits follow the table (V202612092200). The messages repeat the service's; {@code toString} hides the number. */
    record NewBankAccountRequest(
            @NotBlank(message = "Enter the account holder's name.") @Size(max = 200) String holderName,
            @NotBlank(message = "Enter an 11-character IFSC like HDFC0001234.") @Pattern(regexp = "\\s*[A-Za-z]{4}0[A-Za-z0-9]{6}\\s*", message = "Enter an 11-character IFSC like HDFC0001234.") String ifsc,
            @Size(max = 200) String bankName,
            @Size(max = 200) String branchName,
            @NotBlank(message = "Enter an account number of 9 to 18 digits.") @Pattern(regexp = "\\s*[0-9]{9,18}\\s*", message = "Enter an account number of 9 to 18 digits.") String accountNumber,
            @NotBlank(message = "Type the account number again.") @Size(max = 20) String confirmAccountNumber) {
        @Override
        public String toString() {
            return "NewBankAccountRequest[ifsc=" + ifsc + "]";
        }
    }

    record BankAccountUpdateRequest(
            @NotBlank(message = "Enter the account holder's name.") @Size(max = 200) String holderName,
            @NotNull Boolean active) {
    }
}
