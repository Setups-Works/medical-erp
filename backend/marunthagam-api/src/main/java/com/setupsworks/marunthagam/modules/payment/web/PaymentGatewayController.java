package com.setupsworks.marunthagam.modules.payment.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.payment.dto.request.ConnectPaymentGatewayRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.PaymentGatewayResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.PaymentGatewayWebhookResponse;
import com.setupsworks.marunthagam.modules.payment.service.GatewayWebhookService;
import com.setupsworks.marunthagam.modules.payment.service.PaymentGatewayService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** ADM-01: the business's own payment provider. */
@Tag(name = "Integrations")
@RestController
@RequestMapping(path = "/api/v1/payment-gateway", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("payment.gateway.manage")
class PaymentGatewayController {

    private final PaymentGatewayService service;
    private final GatewayWebhookService webhooks;

    PaymentGatewayController(PaymentGatewayService service, GatewayWebhookService webhooks) {
        this.webhooks = webhooks;
        this.service = service;
    }

    @GetMapping
    PaymentGatewayResponse getPaymentGateway() {
        return service.status();
    }

    @PutMapping
    PaymentGatewayResponse connectPaymentGateway(@Valid @RequestBody ConnectPaymentGatewayRequest body) {
        return service.connect(body);
    }

    @Operation(summary = "Make (or replace) the address and secret Razorpay uses to tell us about payments",
            description = "The secret is in this answer only. Calling again replaces it. 409 PAYMENT_GATEWAY_NOT_CONNECTED.")
    @PostMapping("/webhook")
    PaymentGatewayWebhookResponse makePaymentGatewayWebhook() {
        return webhooks.make();
    }

    @PostMapping("/test")
    PaymentGatewayResponse testPaymentGateway() {
        return service.test();
    }
}
