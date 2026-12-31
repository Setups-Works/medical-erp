package com.setupsworks.marunthagam.modules.sales.web;

import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceVerificationResponse;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoicePrintService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Invoice verification page behind the printed QR (POS-25). Public, because whoever scans the QR has no account; the
 * random token is the key. Read only; shows number, date, status, total, shop and company, nothing else. Rate-limited
 * per IP (meno.rate-limit.rules.invoice-verification).
 */
@RestController
@RequestMapping(path = "/api/v1/public/invoice-verification/{token}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales invoices")
class InvoiceVerificationController {

    private final SalesInvoicePrintService service;

    InvoiceVerificationController(SalesInvoicePrintService service) {
        this.service = service;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "Check a printed invoice from its QR code",
            description = "404 SALES_VERIFICATION_NOT_FOUND for an unknown, malformed or draft token: one answer, so tokens can't be probed.")
    SalesInvoiceVerificationResponse verify(@PathVariable String token) {
        return service.verify(token);
    }
}
