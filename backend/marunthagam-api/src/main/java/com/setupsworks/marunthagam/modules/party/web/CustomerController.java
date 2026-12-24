package com.setupsworks.marunthagam.modules.party.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.domain.PartyInput;
import com.setupsworks.marunthagam.modules.party.service.PartyAddService;
import com.setupsworks.marunthagam.modules.party.service.PartyAddService.Created;
import com.setupsworks.marunthagam.modules.party.service.CustomerContactService;
import com.setupsworks.marunthagam.modules.party.service.CustomerDetailService;
import com.setupsworks.marunthagam.modules.party.service.CustomerDetailService.CustomerDetail;
import com.setupsworks.marunthagam.modules.party.service.CustomerListService;
import com.setupsworks.marunthagam.modules.party.service.CustomerSaleCheckService;
import com.setupsworks.marunthagam.modules.party.service.CustomerListService.CustomerPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
    private final PartyAddService adder;
    private final CustomerSaleCheckService saleCheck;
    private final CustomerContactService contacts;

    @io.swagger.v3.oas.annotations.media.Schema(name = "CustomerContactRequest")
    record ContactRequest(
            @NotBlank(message = "Name is required.") @Size(max = 200, message = "Name can be up to 200 characters.")
            @Pattern(regexp = PartyInput.NAME_PATTERN, message = PartyInput.NAME_MESSAGE) String name,
            @NotBlank(message = PartyInput.MOBILE_MESSAGE)
            @Pattern(regexp = PartyInput.MOBILE_PATTERN, message = PartyInput.MOBILE_MESSAGE) String mobile,
            @Valid PartyInput.Address address) {
    }

    CustomerController(CustomerListService service, CustomerDetailService details, PartyAddService adder,
            CustomerSaleCheckService saleCheck, CustomerContactService contacts) {
        this.service = service;
        this.details = details;
        this.adder = adder;
        this.saleCheck = saleCheck;
        this.contacts = contacts;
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

    @Operation(summary = "What to warn about when this customer is chosen for a sale (PTY-15)",
            description = "A GSTIN the GST portal last showed as cancelled or suspended gives a warning; the sale is never blocked. "
                    + "Needs party.customer.view or sales.invoice.view.")
    @ApiResponse(responseCode = "200", description = "gstStatus (ACTIVE, CANCELLED, SUSPENDED or empty when never checked) and the warning text, if any")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also another tenant's customer)")
    @GetMapping("/{id}/sale-check")
    CustomerSaleCheckService.SaleCheck saleCheck(@PathVariable UUID id) {
        return saleCheck.check(id);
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
    ResponseEntity<Created> addCustomer(@Valid @RequestBody PartyInput.Create body) {
        Created created = adder.addCustomer(body);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + created.id()))
                .header(HttpHeaders.ETAG, Versions.etag(created.version())).body(created);
    }

    @Operation(summary = "Correct a customer's name, mobile and billing address",
            description = "If-Match: the customer's version. Leave address out to keep it. Bills already made don't change.")
    @ApiResponse(responseCode = "200", description = "The changed customer")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_CUSTOMER_NAME_TAKEN, PARTY_MERGED")
    @PutMapping(path = "/{id}/contact", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CustomerDetail> changeCustomerContact(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ContactRequest r) {
        CustomerDetail d = contacts.change(id, r.name(), r.mobile(), r.address(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().eTag("\"" + d.version() + "\"").body(d);
    }
}
