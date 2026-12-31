package com.setupsworks.marunthagam.modules.party.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.dto.request.CustomerContactRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerPageResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.CustomerSaleCheckResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyCreatedResponse;
import com.setupsworks.marunthagam.modules.party.service.CustomerService;
import com.setupsworks.marunthagam.modules.party.service.PartyAddService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customers and retailers (PTY-02 / PTY-03). Permissions are checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customers", description = "The customer and retailer master: list and search.")
class CustomerController {

    private static final String VIEW = "party.customer.view";
    private static final String CREATE = "party.customer.create";

    private final CustomerService service;
    private final PartyAddService adder;

    CustomerController(CustomerService service, PartyAddService adder) {
        this.service = service;
        this.adder = adder;
    }

    @Operation(summary = "Customers and retailers by name (page envelope)",
            description = "q searches name, code, GSTIN and phone (2+ characters; names starting with it come "
                    + "first). type is CUSTOMER or RETAILER (omit for both). active is omitted for all. "
                    + "Never suppliers or doctors.")
    @ApiResponse(responseCode = "200", description = "One page of customers and retailers")
    @ApiResponse(responseCode = "400", description = "PARTY_SEARCH_TOO_SHORT, PARTY_TYPE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission(VIEW)
    CustomerPageResponse listCustomers(@RequestParam(required = false) @Size(max = 100) String q,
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
    @RequiresPermission(VIEW)
    ResponseEntity<CustomerDetailResponse> getCustomer(@PathVariable UUID id) {
        CustomerDetailResponse customer = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(customer.version())).body(customer);
    }

    @Operation(summary = "What to warn about when this customer is chosen for a sale (PTY-15)",
            description = "A GSTIN the GST portal last showed as cancelled or suspended gives a warning; the sale is never blocked. "
                    + "Needs party.customer.view or sales.invoice.view.")
    @ApiResponse(responseCode = "200", description = "gstStatus (ACTIVE, CANCELLED, SUSPENDED or empty when never checked) and the warning text, if any")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also another tenant's customer)")
    @GetMapping("/{id}/sale-check")
    @RequiresPermission({ VIEW, "sales.invoice.view" })
    CustomerSaleCheckResponse saleCheck(@PathVariable UUID id) {
        return service.saleCheck(id);
    }

    @Operation(summary = "Add a customer or retailer",
            description = "Creates the party with its contacts, addresses and licences in one transaction. kind is an "
                    + "option of customer_type (RETAILER makes a RETAILER party, the others a CUSTOMER party); registrationType decides whether a GSTIN is required, allowed or not "
                    + "(see /api/v1/party-options). An empty code takes the next automatic one. Exactly one PRIMARY "
                    + "contact (with a mobile) and one BILLING address (its state equals the GSTIN state). "
                    + "RULES (the builder's, Prakalya to confirm): one name per type, one GSTIN per type, one code per "
                    + "pharmacy; licences are stored as given, an expired one is not refused; no scan upload.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED with errors[]")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PARTY_CUSTOMER_NAME_TAKEN, PARTY_CUSTOMER_GSTIN_TAKEN, "
            + "PARTY_CODE_TAKEN, PARTY_DUPLICATE")
    @ApiResponse(responseCode = "422", description = "PARTY_OPTION_INVALID, PARTY_GSTIN_REQUIRED, "
            + "PARTY_GSTIN_NOT_ALLOWED, PARTY_GSTIN_INVALID, PARTY_GSTIN_STATE_MISMATCH, "
            + "PARTY_PRIMARY_CONTACT_REQUIRED, PARTY_BILLING_ADDRESS_REQUIRED, PARTY_LICENCE_INVALID and related")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(CREATE)
    ResponseEntity<PartyCreatedResponse> addCustomer(@Valid @RequestBody PartyCreateRequest body) {
        PartyCreatedResponse created = adder.addCustomer(body);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + created.id()))
                .header(HttpHeaders.ETAG, Versions.etag(created.version())).body(created);
    }

    @Operation(summary = "Correct a customer's name, mobile and billing address",
            description = "If-Match: the customer's version. Leave address out to keep it. Bills already made don't change.")
    @ApiResponse(responseCode = "200", description = "The changed customer")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_CUSTOMER_NAME_TAKEN, PARTY_MERGED")
    @PutMapping(path = "/{id}/contact", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(CREATE)
    ResponseEntity<CustomerDetailResponse> changeCustomerContact(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CustomerContactRequest r) {
        CustomerDetailResponse d = service.changeContact(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().eTag("\"" + d.version() + "\"").body(d);
    }
}
