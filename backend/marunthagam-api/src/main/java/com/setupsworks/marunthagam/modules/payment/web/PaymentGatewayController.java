package com.setupsworks.marunthagam.modules.payment.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.payment.service.PaymentGatewayService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Integrations")
@RestController
@RequestMapping(path = "/api/v1/payment-gateway", produces = MediaType.APPLICATION_JSON_VALUE)
class PaymentGatewayController {

    private final PaymentGatewayService service;

    PaymentGatewayController(PaymentGatewayService service) {
        this.service = service;
    }

    @GetMapping
    PaymentGatewayService.Status getPaymentGateway() {
        return service.status();
    }

    @PutMapping
    PaymentGatewayService.Status connectPaymentGateway(@Valid @RequestBody PaymentGatewayService.Connect body) {
        return service.connect(body);
    }

    @PostMapping("/test")
    PaymentGatewayService.Status testPaymentGateway() {
        return service.test();
    }
}
