package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.DocumentMasterUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.NewDocumentMasterRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DocumentMasterPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DocumentMasterResponse;
import com.setupsworks.marunthagam.modules.sales.service.DocumentMasterService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
 * The document masters (/masters/salesmen, DOC-04). {@code kind} is one of salesmen, transporters,
 * terms-and-conditions, narrations, payment-modes. The permission is checked here; the tenant from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/document-masters", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.master.view")
@Tag(name = "Document masters", description = "Salesmen and agents, transporters, terms and conditions, narrations and "
        + "payment modes: what sales and purchase documents pick from.")
class DocumentMasterController {

    private final DocumentMasterService service;

    DocumentMasterController(DocumentMasterService service) {
        this.service = service;
    }

    @Operation(summary = "Masters of one kind (page envelope)", description = "kind: salesmen, transporters, "
            + "terms-and-conditions, narrations, payment-modes, routes or agents. q finds names (and codes) containing it, those "
            + "starting with it first; active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of masters")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_MASTER_KIND_UNKNOWN")
    @GetMapping("/{kind}")
    DocumentMasterPageResponse listDocumentMasters(@PathVariable String kind,
            @RequestParam(required = false) @Size(max = 100) String q, @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(kind, q, active, page, size);
    }

    @Operation(summary = "Add a master", description = "Fields the kind doesn't carry are ignored: code (salesmen, "
            + "payment-modes, agents), mobile (salesmen, transporters, agents), email and commissionPercent (salesmen, agents), gstin "
            + "(transporters, agents), pan (agents), body (terms-and-conditions). The name must be free ignoring case and extra spaces.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED) or SALES_MASTER_* field codes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_MASTER_KIND_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "SALES_<KIND>_CODE_TAKEN, SALES_<KIND>_NAME_TAKEN")
    @RequiresPermission("sales.master.manage")
    @PostMapping(path = "/{kind}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DocumentMasterResponse> createDocumentMaster(@PathVariable String kind,
            @Valid @RequestBody NewDocumentMasterRequest r) {
        DocumentMasterResponse m = service.create(kind, r);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(m.version())).body(m);
    }

    @Operation(summary = "Change a master (whole set of values)", description = "If-Match: its version. Saving without "
            + "changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED) or SALES_MASTER_* field codes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_<KIND>_NOT_FOUND (also another business's), SALES_MASTER_KIND_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "SALES_<KIND>_CODE_TAKEN, SALES_<KIND>_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("sales.master.manage")
    @PutMapping(path = "/{kind}/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DocumentMasterResponse> updateDocumentMaster(@PathVariable String kind, @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DocumentMasterUpdateRequest r) {
        DocumentMasterResponse m = service.update(kind, id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(m.version())).body(m);
    }
}
