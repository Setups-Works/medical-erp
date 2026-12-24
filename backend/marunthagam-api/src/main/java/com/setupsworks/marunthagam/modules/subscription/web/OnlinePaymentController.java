package com.setupsworks.marunthagam.modules.subscription.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.subscription.service.OnlinePaymentService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Tag(name = "Platform billing")
@RestController
class OnlinePaymentController {

    private final OnlinePaymentService service;
    private final ObjectMapper json;

    OnlinePaymentController(OnlinePaymentService service, ObjectMapper json) {
        this.service = service;
        this.json = json;
    }

    @Operation(summary = "Get the link to pay an invoice online")
    @PostMapping(path = "/api/v1/subscription/invoices/{invoiceId}/payment-link",
            produces = MediaType.APPLICATION_JSON_VALUE)
    OnlinePaymentService.PaymentLink createSubscriptionPaymentLink(@PathVariable UUID invoiceId) {
        return service.payLink(invoiceId);
    }

    @Operation(summary = "Ask the payment provider whether an invoice has been paid")
    @PostMapping(path = "/api/v1/subscription/invoices/{invoiceId}/payment-check")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void checkSubscriptionPayment(@PathVariable UUID invoiceId) {
        service.check(invoiceId);
    }

    /** Public: the provider has no account. The signature over the raw body is the sign-in. */
    @Operation(summary = "Payment provider events for Marunthagam's invoices")
    @PostMapping(path = "/api/v1/public/billing-gateway/webhook")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receiveBillingGatewayEvent(@RequestBody byte[] body,
            @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature) {
        service.requireSignature(body, signature);
        String linkId;
        try {
            linkId = json.readTree(body).path("payload").path("payment_link").path("entity").path("id").asString("");
        } catch (JacksonException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SUBSCRIPTION_WEBHOOK_INVALID", "The message is not JSON.");
        }
        if (!linkId.isEmpty()) {
            service.webhook(body, signature, linkId);
        }
    }
}
