package com.setupsworks.marunthagam.modules.payment.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.service.BankAccountService;
import com.setupsworks.marunthagam.modules.payment.service.SupplierBankService;
import com.setupsworks.marunthagam.modules.payment.service.SupplierBankService.SupplierBank;
import com.setupsworks.marunthagam.common.web.Versions;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A supplier's bank account (PTY-01). Permissions are checked in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/suppliers/{supplierId}/bank-account", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Supplier bank account", description = "The number is stored encrypted and only its last four digits come back.")
class SupplierBankController {

    private final SupplierBankService service;

    SupplierBankController(SupplierBankService service) {
        this.service = service;
    }

    @Operation(summary = "The supplier's bank account (null while there is none)")
    @ApiResponse(responseCode = "200", description = "The account, or none")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_SUPPLIER_NOT_FOUND (also another business's)")
    @GetMapping
    SupplierBank supplierBankAccount(@PathVariable UUID supplierId) {
        return service.get(supplierId);
    }

    @Operation(summary = "Add or replace the supplier's bank account",
            description = "The number is typed twice. Replacing needs If-Match: the version shown.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, PAYMENT_BANK_*")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_SUPPLIER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "503", description = "PAYMENT_VAULT_NOT_CONFIGURED")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierBank saveSupplierBankAccount(@PathVariable UUID supplierId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SupplierBankRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        return service.save(supplierId, new BankAccountService.NewAccount(r.holderName(), r.ifsc(), r.bankName(),
                r.branchName(), r.accountNumber(), r.confirmAccountNumber()), version, r.upiId());
    }

    @Operation(summary = "Add another bank account", description = "After the main one; at most party.bank_max_accounts in all. With approval on it waits like a change.")
    @ApiResponse(responseCode = "200", description = "Added, or waiting for approval")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, PAYMENT_BANK_*")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_SUPPLIER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PAYMENT_BANK_PRIMARY_FIRST, PAYMENT_BANK_CHANGE_PENDING")
    @ApiResponse(responseCode = "422", description = "PAYMENT_BANK_TOO_MANY")
    @PostMapping(path = "/accounts", consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierBank addSupplierBankAccount(@PathVariable UUID supplierId, @Valid @RequestBody SupplierBankRequest r) {
        return service.addAccount(supplierId, new BankAccountService.NewAccount(r.holderName(), r.ifsc(), r.bankName(),
                r.branchName(), r.accountNumber(), r.confirmAccountNumber()), r.upiId());
    }

    @Operation(summary = "Remove an extra bank account", description = "The main account can't be removed.")
    @ApiResponse(responseCode = "200", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_SUPPLIER_NOT_FOUND, PAYMENT_BANK_ACCOUNT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PAYMENT_BANK_PRIMARY_KEPT")
    @DeleteMapping("/accounts/{accountId}")
    SupplierBank removeSupplierBankAccount(@PathVariable UUID supplierId, @PathVariable UUID accountId) {
        return service.removeAccount(supplierId, accountId);
    }

    @Operation(summary = "Make an extra account the main one", description = "Needs party.bank.approve while approval is on.")
    @ApiResponse(responseCode = "200", description = "Done")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_SUPPLIER_NOT_FOUND, PAYMENT_BANK_ACCOUNT_NOT_FOUND")
    @PostMapping("/accounts/{accountId}/make-primary")
    SupplierBank makeSupplierBankAccountPrimary(@PathVariable UUID supplierId, @PathVariable UUID accountId) {
        return service.makePrimary(supplierId, accountId);
    }

    @Operation(summary = "Approve a waiting bank change", description = "A different person from the one who asked, holding party.bank.approve.")
    @ApiResponse(responseCode = "200", description = "Approved; the account is replaced")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PAYMENT_BANK_SELF_APPROVAL")
    @ApiResponse(responseCode = "404", description = "PAYMENT_BANK_CHANGE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PAYMENT_BANK_CHANGE_CLOSED, PAYMENT_BANK_CHANGE_STALE")
    @PostMapping("/changes/{changeId}/approve")
    SupplierBank approveSupplierBankChange(@PathVariable UUID supplierId, @PathVariable UUID changeId) {
        return service.approve(supplierId, changeId);
    }

    @Operation(summary = "Reject a waiting bank change")
    @ApiResponse(responseCode = "200", description = "Rejected; the account in use is unchanged")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PAYMENT_BANK_SELF_APPROVAL")
    @ApiResponse(responseCode = "404", description = "PAYMENT_BANK_CHANGE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PAYMENT_BANK_CHANGE_CLOSED")
    @PostMapping(path = "/changes/{changeId}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierBank rejectSupplierBankChange(@PathVariable UUID supplierId, @PathVariable UUID changeId,
            @Valid @RequestBody BankChangeDecision r) {
        return service.reject(supplierId, changeId, r.note());
    }

    @Operation(summary = "Withdraw your own waiting bank change")
    @ApiResponse(responseCode = "200", description = "Withdrawn")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PAYMENT_BANK_NOT_YOURS")
    @ApiResponse(responseCode = "404", description = "PAYMENT_BANK_CHANGE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PAYMENT_BANK_CHANGE_CLOSED")
    @PostMapping("/changes/{changeId}/withdraw")
    SupplierBank withdrawSupplierBankChange(@PathVariable UUID supplierId, @PathVariable UUID changeId) {
        return service.withdraw(supplierId, changeId);
    }

    record BankChangeDecision(@Size(max = 200) String note) {
    }

    /** Limits follow the table (V202612121400). The messages repeat the service's; {@code toString} hides the number. */
    record SupplierBankRequest(
            @NotBlank(message = "Enter the account holder's name.") @Size(max = 200) String holderName,
            @NotBlank(message = "Enter an 11-character IFSC like HDFC0001234.") @Pattern(regexp = "\\s*[A-Za-z]{4}0[A-Za-z0-9]{6}\\s*", message = "Enter an 11-character IFSC like HDFC0001234.") String ifsc,
            @Size(max = 200) String bankName,
            @Size(max = 200) String branchName,
            @Size(max = 100) String upiId,
            @NotBlank(message = "Enter an account number of 9 to 18 digits.") @Pattern(regexp = "\\s*[0-9]{9,18}\\s*", message = "Enter an account number of 9 to 18 digits.") String accountNumber,
            @NotBlank(message = "Type the account number again.") @Size(max = 20) String confirmAccountNumber) {
        @Override
        public String toString() {
            return "SupplierBankRequest[ifsc=" + ifsc + "]";
        }
    }
}
