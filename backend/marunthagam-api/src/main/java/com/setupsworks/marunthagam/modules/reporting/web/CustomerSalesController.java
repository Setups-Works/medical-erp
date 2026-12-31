package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerSalesService;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerSalesService.CustomerSales;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customer-wise sales (RPT-02, ANX-03). Permission is checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/sales/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer-wise sales", description = "Each customer's sales against the period before, with a status.")
class CustomerSalesController {

    private final CustomerSalesService service;

    CustomerSalesController(CustomerSalesService service) {
        this.service = service;
    }

    @Operation(operationId = "getCustomerSales", summary = "Customer-wise sales for a period against the period just before it",
            description = "Needs reporting.salesregister.view. from / to default to the last 90 days (configuration); status = NEW, GROWING, STEADY, DECLINING or DORMANT. Walk-in bills are in the summary only.")
    @GetMapping
    CustomerSales get(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.report(branchId, from, to, q, status, page, size);
    }

    @Operation(operationId = "exportCustomerSales", summary = "Download the customer-wise sales as a CSV file", description = "The same filters as the list. Needs reporting.salesregister.export; audited.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "The file", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
            HttpServletResponse response) {
        service.export(branchId, from, to, q, status, ReportDownload.sink(response));
    }
}
