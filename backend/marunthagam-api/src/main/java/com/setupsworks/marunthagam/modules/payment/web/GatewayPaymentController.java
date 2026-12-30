package com.setupsworks.marunthagam.modules.payment.web;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.payment.service.GatewayRefundService;
import com.setupsworks.marunthagam.modules.payment.service.GatewayWebhookService;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/** POS-08: online payments after the counter: which bill they are on, what never reached a bill, and refunds. */
@Tag(name = "Online payments")
@RestController
class GatewayPaymentController {

    private static final String PATH = "/api/v1/online-payments";

    private final GatewayRefundService service;
    private final GatewayWebhookService webhooks;

    GatewayPaymentController(GatewayRefundService service, GatewayWebhookService webhooks) {
        this.service = service;
        this.webhooks = webhooks;
    }

    @Operation(operationId = "listOnlinePayments", summary = "Payments asked for through Razorpay, newest first",
            description = "Needs payment.online.view. show: UNBILLED (paid, on no bill), PAID, REFUNDED or ALL. Own branches only.")
    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    GatewayRefundService.PageView list(@RequestParam(defaultValue = "ALL") @Pattern(regexp = "UNBILLED|PAID|REFUNDED|ALL") String show,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(show, branchId, from, to, page, size);
    }

    @Operation(operationId = "getOnlinePayment", summary = "One online payment, its refunds and the credit notes it can pay out",
            description = "Needs payment.online.view. 404 PAYMENT_REQUEST_NOT_FOUND.")
    @GetMapping(path = PATH + "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    GatewayRefundService.PaymentView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "recheckOnlinePayment", summary = "Ask Razorpay again about this payment and its refunds",
            description = "Needs payment.online.view. 502 PAYMENT_GATEWAY_UNAVAILABLE.")
    @PostMapping(path = PATH + "/{id}/check", produces = MediaType.APPLICATION_JSON_VALUE)
    GatewayRefundService.PaymentView check(@PathVariable UUID id) {
        return service.check(id);
    }

    @Operation(operationId = "refundOnlinePayment", summary = "Send money back to the customer through Razorpay",
            description = "Needs payment.online.refund and an Idempotency-Key: a retry returns the same refund. Money on a bill needs a "
                    + "posted credit note settled by refund. 409 PAYMENT_REQUEST_NOT_PAID, PAYMENT_GATEWAY_NOT_CONNECTED; "
                    + "422 PAYMENT_REFUND_TOO_MUCH, PAYMENT_REFUND_NEEDS_RETURN, PAYMENT_REFUND_NOTE_INVALID, "
                    + "PAYMENT_REFUND_AMOUNT_TOO_SMALL, COMMON_IDEMPOTENCY_MISMATCH.")
    @PostMapping(path = PATH + "/{id}/refunds", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<GatewayRefundService.PaymentView> refund(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{8,64}") String idempotencyKey,
            @Valid @RequestBody GatewayRefundService.Ask body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.refund(id, body, idempotencyKey));
    }

    /** Called by Razorpay, not by the app, so it is not in the API description. */
    @Hidden
    @PostMapping("/api/v1/public/payment-gateway/{hookId}/webhook")
    ResponseEntity<Void> receive(@PathVariable UUID hookId, @RequestBody byte[] body,
            @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature) {
        return ResponseEntity.status(webhooks.receive(hookId, body, signature) ? HttpStatus.NO_CONTENT : HttpStatus.UNAUTHORIZED).build();
    }
}
