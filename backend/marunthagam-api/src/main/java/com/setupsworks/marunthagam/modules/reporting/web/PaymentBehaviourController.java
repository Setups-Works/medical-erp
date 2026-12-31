package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.PaymentBehaviourService;
import com.setupsworks.marunthagam.modules.reporting.service.PaymentBehaviourService.BehaviourPage;
import com.setupsworks.marunthagam.modules.reporting.service.PaymentBehaviourService.Grouping;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customer payment behaviour (RPT-19). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/reports/payment-behaviour", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Payment behaviour", description = "How promptly customers pay.")
class PaymentBehaviourController {

    private final PaymentBehaviourService service;

    PaymentBehaviourController(PaymentBehaviourService service) {
        this.service = service;
    }

    @Operation(summary = "Average payment days, delay and late bills by customer or area",
            description = "Without dates, the last 90 days of receipts.")
    @GetMapping
    BehaviourPage rows(@RequestParam(defaultValue = "CUSTOMER") Grouping by,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.rows(by, from, to, page, size);
    }

    @Operation(summary = "Download the payment behaviour report (CSV)")
    @GetMapping(path = "/export", produces = "text/csv")
    void export(@RequestParam(defaultValue = "CUSTOMER") Grouping by,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.export(by, from, to, ReportDownload.sink(response));
    }
}
