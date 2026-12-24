package com.setupsworks.marunthagam.modules.subscription.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Invoice;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Profile;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseInvoiceService;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseInvoiceService.Invoices;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseInvoiceService.ProfileView;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseInvoiceService.Raise;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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
import org.springframework.web.bind.annotation.RestController;

/** GST invoices for license sales (LIC-11). Marunthagam staff only. */
@RestController
@RequestMapping(path = "/api/v1/platform", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform license invoices", description = "Marunthagam staff only: GST invoices to license buyers.")
class LicenseInvoiceController {

    record BillingProfileRequest(LocalDate effectiveFrom, @NotBlank @Size(max = 200) String legalName,
            @NotBlank @Size(max = 500) String address, @NotBlank @Size(max = 15) String gstin,
            @NotBlank @Pattern(regexp = "[0-9]{6,8}") String sacCode,
            @NotBlank @Pattern(regexp = "[0-9]{1,3}(\\.[0-9]{1,2})?") String gstRate,
            @NotBlank @Size(max = 4) String invoicePrefix, @NotBlank @Size(max = 4) String creditPrefix) {
    }

    record LicenseInvoiceRequest(
            @NotBlank @Pattern(regexp = "[0-9]{1,12}(\\.[0-9]{1,2})?") String amount,
            @NotBlank @Size(max = 500) String buyerAddress, @Pattern(regexp = "[0-9]{2}") String buyerStateCode,
            @Size(max = 15) String buyerGstin, Boolean sendEmail) {
    }

    record CreditNoteRequest(@NotBlank @Size(max = 300) String reason) {
    }

    private final LicenseInvoiceService service;

    LicenseInvoiceController(LicenseInvoiceService service) {
        this.service = service;
    }

    @Operation(summary = "Marunthagam's billing details in force today")
    @GetMapping("/billing-profile")
    ProfileView getBillingProfile() {
        return service.profile();
    }

    @Operation(summary = "Set Marunthagam's billing details from a date")
    @PutMapping(path = "/billing-profile", consumes = MediaType.APPLICATION_JSON_VALUE)
    ProfileView saveBillingProfile(@Valid @RequestBody BillingProfileRequest r) {
        return service.saveProfile(new Profile(r.effectiveFrom(), r.legalName(), r.address(), r.gstin(), r.sacCode(),
                new BigDecimal(r.gstRate()), r.invoicePrefix(), r.creditPrefix()));
    }

    @Operation(summary = "Invoices and credit notes of a license")
    @GetMapping("/licenses/{id}/invoices")
    Invoices listLicenseInvoices(@PathVariable UUID id) {
        return service.list(id);
    }

    @Operation(summary = "Raise a GST invoice for a license")
    @ApiResponse(responseCode = "201", description = "Raised")
    @ApiResponse(responseCode = "409", description = "SUBSCRIPTION_BILLING_NOT_CONFIGURED")
    @PostMapping(path = "/licenses/{id}/invoices", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Invoice> raiseLicenseInvoice(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @Valid @RequestBody LicenseInvoiceRequest r) {
        Invoice invoice = service.raise(id,
                new Raise(new BigDecimal(r.amount()), r.buyerAddress(), r.buyerStateCode(), r.buyerGstin()), idempotencyKey);
        if (Boolean.TRUE.equals(r.sendEmail())) {
            service.emailInvoice(invoice);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(invoice);
    }

    @Operation(summary = "Reverse an invoice with a full credit note")
    @ApiResponse(responseCode = "201", description = "Raised")
    @PostMapping(path = "/license-invoices/{invoiceId}/credit-note", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Invoice> creditLicenseInvoice(@PathVariable UUID invoiceId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @Valid @RequestBody CreditNoteRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.creditNote(invoiceId, r.reason(), idempotencyKey));
    }
}
