package com.setupsworks.marunthagam.modules.reporting.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.reporting.service.CashForecastService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Cash-flow forecast", description = "Expected receipts and payments by week.")
class CashForecastController {

    private final CashForecastService service;

    CashForecastController(CashForecastService service) {
        this.service = service;
    }

    @Operation(operationId = "getCashForecast", summary = "Cash-flow forecast", description = "Needs accounting.books.view.")
    @GetMapping(path = "/api/v1/reports/cash-forecast", produces = MediaType.APPLICATION_JSON_VALUE)
    CashForecastService.Forecast forecast(@RequestParam(defaultValue = "8") int weeks) {
        return service.forecast(weeks);
    }
}
