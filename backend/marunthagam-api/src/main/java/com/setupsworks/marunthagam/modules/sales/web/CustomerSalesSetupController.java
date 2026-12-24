package com.setupsworks.marunthagam.modules.sales.web;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.service.CustomerSalesSetupService;
import com.setupsworks.marunthagam.modules.sales.service.CustomerSalesSetupService.SalesSetup;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A wholesale customer's price level, route and salesman (PTY-03). Tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/customers/{customerId}/sales-setup", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer sales setup", description = "Price level, delivery route and salesman of a wholesale customer.")
class CustomerSalesSetupController {

    private final CustomerSalesSetupService service;

    CustomerSalesSetupController(CustomerSalesSetupService service) {
        this.service = service;
    }

    record SalesSetupRequest(@Size(max = 10) String rateLevel, UUID routeId, UUID salesmanId, UUID agentId,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal salesmanCommissionPercent,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal agentCommissionPercent) {
    }

    @Operation(summary = "What is set and what can be picked")
    @ApiResponse(responseCode = "200", description = "The setup")
    @ApiResponse(responseCode = "404", description = "SALES_CUSTOMER_NOT_FOUND (also a retail customer)")
    @GetMapping
    SalesSetup customerSalesSetup(@PathVariable UUID customerId) {
        return service.get(customerId);
    }

    @Operation(summary = "Change it", description = "If-Match once something is set.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400",
            description = "SALES_RATE_LEVEL_INVALID, SALES_ROUTE_INVALID, SALES_SALESMAN_INVALID, "
                    + "SALES_AGENT_INVALID, SALES_COMMISSION_INVALID")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    SalesSetup saveCustomerSalesSetup(@PathVariable UUID customerId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SalesSetupRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        return service.save(customerId, r.rateLevel(), r.routeId(), r.salesmanId(), version, r.agentId(),
                r.salesmanCommissionPercent(), r.agentCommissionPercent());
    }
}
