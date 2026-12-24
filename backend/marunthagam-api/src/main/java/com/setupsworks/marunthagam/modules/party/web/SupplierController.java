package com.setupsworks.marunthagam.modules.party.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.domain.PartyInput;
import com.setupsworks.marunthagam.modules.party.service.PartyAddService;
import com.setupsworks.marunthagam.modules.party.service.PartyAddService.Created;
import com.setupsworks.marunthagam.modules.party.service.SupplierDetailService;
import com.setupsworks.marunthagam.modules.party.service.SupplierDetailService.SupplierDetail;
import com.setupsworks.marunthagam.modules.party.service.SupplierListService;
import com.setupsworks.marunthagam.modules.party.service.SupplierListService.SupplierPage;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Supplier list (PTY-01, {@code party.supplier.view}). Permission is checked in the service; tenant from the token
 * only. Creating and editing suppliers come with the Add supplier and Supplier details pages.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/suppliers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Suppliers", description = "The supplier master: list and search.")
class SupplierController {

    private final SupplierListService service;
    private final SupplierDetailService details;
    private final PartyAddService adder;

    SupplierController(SupplierListService service, SupplierDetailService details, PartyAddService adder) {
        this.service = service;
        this.details = details;
        this.adder = adder;
    }

    @Operation(summary = "Suppliers by name (page envelope)",
            description = "q searches name, code, GSTIN and phone (2+ characters; names starting with it come "
                    + "first). active is omitted for all suppliers. Only suppliers, never customers or doctors.")
    @ApiResponse(responseCode = "200", description = "One page of suppliers")
    @ApiResponse(responseCode = "400", description = "PARTY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    SupplierPage listSuppliers(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "One supplier (Supplier details)", description = "ETag = the supplier's version.")
    @ApiResponse(responseCode = "200", description = "The supplier")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also a customer or doctor, or "
            + "another tenant's supplier)")
    @GetMapping("/{id}")
    ResponseEntity<SupplierDetail> getSupplier(@PathVariable UUID id) {
        SupplierDetail supplier = details.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(supplier.version())).body(supplier);
    }

    @Operation(summary = "Add a supplier",
            description = "Creates the party with its contacts, addresses and licences in one transaction. kind is an "
                    + "option of vendor_type; registrationType decides whether a GSTIN is required, allowed or not "
                    + "(see /api/v1/party-options). An empty code takes the next automatic one. Exactly one PRIMARY "
                    + "contact (with a mobile) and one BILLING address (its state equals the GSTIN state). "
                    + "RULES (the builder's, Prakalya to confirm): one name per type, one GSTIN per type, one code per "
                    + "pharmacy; licences are stored as given, an expired one is not refused; no scan upload.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED with errors[]")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PARTY_SUPPLIER_NAME_TAKEN, PARTY_SUPPLIER_GSTIN_TAKEN, "
            + "PARTY_CODE_TAKEN, PARTY_DUPLICATE")
    @ApiResponse(responseCode = "422", description = "PARTY_OPTION_INVALID, PARTY_GSTIN_REQUIRED, "
            + "PARTY_GSTIN_NOT_ALLOWED, PARTY_GSTIN_INVALID, PARTY_GSTIN_STATE_MISMATCH, "
            + "PARTY_PRIMARY_CONTACT_REQUIRED, PARTY_BILLING_ADDRESS_REQUIRED, PARTY_LICENCE_INVALID and related")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Created> addSupplier(@Valid @RequestBody PartyInput.Create body) {
        Created created = adder.addSupplier(body);
        return ResponseEntity.created(URI.create("/api/v1/suppliers/" + created.id()))
                .header(HttpHeaders.ETAG, Versions.etag(created.version())).body(created);
    }
}
