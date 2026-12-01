package com.setupsworks.meno.modules.party.web;

import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.party.service.CustomerDetailService;
import com.setupsworks.meno.modules.party.service.CustomerDetailService.CustomerDetail;
import com.setupsworks.meno.modules.party.service.CustomerListService;
import com.setupsworks.meno.modules.party.service.CustomerListService.CustomerPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer list (PTY-02 / PTY-03, {@code party.customer.view}). Permission is checked in the service; tenant from
 * the token only. Creating and editing customers come with the Add customer and Customer details pages.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customers", description = "The customer and retailer master: list and search.")
class CustomerController {

    private final CustomerListService service;

    private final CustomerDetailService details;

    CustomerController(CustomerListService service, CustomerDetailService details) {
        this.service = service;
        this.details = details;
    }

    @Operation(summary = "Customers and retailers by name (page envelope)",
            description = "q searches name, code, GSTIN and phone (2+ characters; names starting with it come "
                    + "first). type is CUSTOMER or RETAILER (omit for both). active is omitted for all. "
                    + "Never suppliers or doctors.")
    @ApiResponse(responseCode = "200", description = "One page of customers and retailers")
    @ApiResponse(responseCode = "400", description = "PARTY_SEARCH_TOO_SHORT, PARTY_TYPE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    CustomerPage listCustomers(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String type,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(q, type, active, page, size);
    }

    @Operation(summary = "One customer or retailer (Customer details)", description = "ETag = the version.")
    @ApiResponse(responseCode = "200", description = "The customer or retailer")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also a supplier or doctor, or "
            + "another tenant's customer)")
    @GetMapping("/{id}")
    ResponseEntity<CustomerDetail> getCustomer(@PathVariable UUID id) {
        CustomerDetail customer = details.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(customer.version())).body(customer);
    }
}
