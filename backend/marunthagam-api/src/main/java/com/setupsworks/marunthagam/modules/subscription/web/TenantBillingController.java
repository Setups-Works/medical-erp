package com.setupsworks.marunthagam.modules.subscription.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Payment;
import com.setupsworks.marunthagam.modules.subscription.service.TenantBillingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Platform billing")
@RestController
class TenantBillingController {

    @io.swagger.v3.oas.annotations.media.Schema(name = "PlatformPaymentRequest")
    record PaymentRequest(@NotNull(message = "Choose the date.") LocalDate paidOn,
            @NotNull(message = "Enter the amount.") @Pattern(regexp = "[0-9]{1,13}(\\.[0-9]{1,2})?", message = "Enter an amount.") String amount,
            @NotBlank(message = "Enter the payment reference.") @Size(max = 100) String reference) {
    }

    private final TenantBillingService service;

    TenantBillingController(TenantBillingService service) {
        this.service = service;
    }

    @Operation(summary = "Marunthagam's invoices to this business, with payments")
    @GetMapping(path = "/api/v1/subscription/invoices", produces = MediaType.APPLICATION_JSON_VALUE)
    TenantBillingService.Bills listTenantBills() {
        return service.bills();
    }

    @Operation(summary = "Record a payment received against an invoice")
    @PostMapping(path = "/api/v1/platform/license-invoices/{invoiceId}/payments",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Payment> recordPlatformPayment(@PathVariable UUID invoiceId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @Valid @RequestBody PaymentRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.record(invoiceId, r.paidOn(), new BigDecimal(r.amount()), r.reference(), idempotencyKey));
    }
}
