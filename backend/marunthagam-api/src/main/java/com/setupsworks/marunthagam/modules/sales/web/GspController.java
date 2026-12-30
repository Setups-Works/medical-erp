package com.setupsworks.marunthagam.modules.sales.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.service.EwayBillService;
import com.setupsworks.marunthagam.modules.sales.service.GspService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The business's GST provider (INT-01). */
@RestController
@RequestMapping(path = "/api/v1/gst-provider", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "GST provider", description = "The business's GSP / IRP account for e-invoices and e-way bills.")
class GspController {

    @Schema(name = "GspConnectionRequest")
    record ConnectionRequest(@NotBlank(message = "Enter the e-invoice address.") @Size(max = 500) String einvoiceUrl, @Size(max = 500) String ewayUrl,
            @NotBlank(message = "Enter the header the key goes in.") @Size(max = 60) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9-]*$", message = "Use letters, digits and -.") String authHeader,
            @Size(max = 2000) @Pattern(regexp = "^[^\\p{Cntrl}]*$") String key,
            @Size(max = 500) String cancelUrl, @Size(max = 6, message = "Give up to 6 more headers.") List<GspService.@NotNull @Valid Header> extraHeaders) {
    }

    private final GspService service;

    GspController(GspService service) {
        this.service = service;
    }

    @Operation(operationId = "getGspConnection", summary = "The connection, without the key")
    @GetMapping
    GspService.View get() {
        return service.view();
    }

    @Operation(operationId = "saveGspConnection", summary = "Save the connection; leave the key, or a header's value, out to keep it")
    @PutMapping
    GspService.View save(@Valid @RequestBody ConnectionRequest b) {
        return service.save(new GspService.Input(b.einvoiceUrl(), b.ewayUrl(), b.authHeader(), b.key(), b.cancelUrl(), b.extraHeaders()));
    }

    @Operation(operationId = "testGspConnection", summary = "Reach the provider with the key without creating anything")
    @PostMapping("/test")
    GspService.View test() {
        return service.test();
    }

    @Operation(operationId = "generateEwayThroughProvider", summary = "Make a prepared e-way bill through the provider")
    @PostMapping("/eway-bills/{id}")
    EwayBillService.Detail eway(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return service.generateEway(id, ifMatch);
    }
}
