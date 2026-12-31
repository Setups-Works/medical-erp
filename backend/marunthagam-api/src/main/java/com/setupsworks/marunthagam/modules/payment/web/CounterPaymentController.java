package com.setupsworks.marunthagam.modules.payment.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.payment.dto.request.CounterPaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.CounterGatewayResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CounterPaymentResponse;
import com.setupsworks.marunthagam.modules.payment.service.CounterPaymentService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

/** POS-08: the counter's payments through the business's own Razorpay account. All need sales.bill.create. */
@Tag(name = "Counter payments")
@RestController
@RequestMapping(path = "/api/v1/counter-payments", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.bill.create")
class CounterPaymentController {

    private final CounterPaymentService service;

    CounterPaymentController(CounterPaymentService service) {
        this.service = service;
    }

    @Operation(operationId = "getCounterGateway", summary = "Whether the counter can ask for a payment online")
    @GetMapping("/gateway")
    CounterGatewayResponse gateway() {
        return service.ready();
    }

    @Operation(operationId = "askCounterPayment", summary = "Ask for an amount: a link to show as a QR",
            description = "Idempotency-Key required: a retry returns the same link. 409 PAYMENT_GATEWAY_OFF, "
                    + "PAYMENT_REQUEST_IN_PROGRESS; 422 PAYMENT_REQUEST_AMOUNT_TOO_SMALL, COMMON_IDEMPOTENCY_MISMATCH; "
                    + "502 PAYMENT_GATEWAY_UNAVAILABLE.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    CounterPaymentResponse ask(
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9._:-]{8,64}") String idempotencyKey,
            @Valid @RequestBody CounterPaymentRequest body) {
        return service.ask(body, idempotencyKey);
    }

    @Operation(operationId = "checkCounterPayment", summary = "Ask Razorpay whether it is paid")
    @PostMapping("/{id}/check")
    CounterPaymentResponse check(@PathVariable UUID id) {
        return service.check(id);
    }

    @Operation(operationId = "cancelCounterPayment", summary = "Stop it being paid; answers PAID if the customer was first")
    @PostMapping("/{id}/cancel")
    CounterPaymentResponse cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }
}
