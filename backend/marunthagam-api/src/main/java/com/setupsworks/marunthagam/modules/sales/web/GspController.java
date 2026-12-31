package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.GspConnectionRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GspConnectionResponse;
import com.setupsworks.marunthagam.modules.sales.service.GspService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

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
@RequiresPermission("sales.gsp.manage")
@Tag(name = "GST provider", description = "The business's GSP / IRP account for e-invoices and e-way bills.")
class GspController {

    private final GspService service;

    GspController(GspService service) {
        this.service = service;
    }

    @Operation(operationId = "getGspConnection", summary = "The connection, without the key")
    @GetMapping
    GspConnectionResponse get() {
        return service.view();
    }

    @Operation(operationId = "saveGspConnection", summary = "Save the connection; leave the key, or a header's value, out to keep it")
    @PutMapping
    GspConnectionResponse save(@Valid @RequestBody GspConnectionRequest b) {
        return service.save(b);
    }

    @Operation(operationId = "testGspConnection", summary = "Reach the provider with the key without creating anything")
    @PostMapping("/test")
    GspConnectionResponse test() {
        return service.test();
    }

    @Operation(operationId = "generateEwayThroughProvider", summary = "Make a prepared e-way bill through the provider")
    @RequiresPermission("sales.eway.manage")
    @PostMapping("/eway-bills/{id}")
    EwayBillDetailResponse eway(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return service.generateEway(id, Versions.fromIfMatch(ifMatch));
    }
}
