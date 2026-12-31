package com.setupsworks.marunthagam.modules.payment.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.service.GatewayWebhookService;

import io.swagger.v3.oas.annotations.Hidden;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** POS-08: Razorpay's own calls about payments. Nobody is signed in, so no permission: the signature is checked instead. */
@RestController
class GatewayWebhookController {

    private final GatewayWebhookService webhooks;

    GatewayWebhookController(GatewayWebhookService webhooks) {
        this.webhooks = webhooks;
    }
    /** Called by Razorpay, not by the app, so it is not in the API description. */
    @Hidden
    @PostMapping("/api/v1/public/payment-gateway/{hookId}/webhook")
    ResponseEntity<Void> receive(@PathVariable UUID hookId, @RequestBody byte[] body,
            @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature) {
        return ResponseEntity.status(webhooks.receive(hookId, body, signature) ? HttpStatus.NO_CONTENT : HttpStatus.UNAUTHORIZED).build();
    }
}
