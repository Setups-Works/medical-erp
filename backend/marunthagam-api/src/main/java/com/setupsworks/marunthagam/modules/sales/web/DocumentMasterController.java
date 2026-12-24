package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.service.DocumentMasterService;
import com.setupsworks.marunthagam.modules.sales.service.DocumentMasterService.DocumentMaster;
import com.setupsworks.marunthagam.modules.sales.service.DocumentMasterService.DocumentMasterPage;
import com.setupsworks.marunthagam.modules.sales.service.DocumentMasterService.MasterChange;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
 * terms-and-conditions, narrations, payment-modes. Permissions are checked in the service; tenant from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/document-masters", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Document masters", description = "Salesmen and agents, transporters, terms and conditions, narrations and "
        + "payment modes: what sales and purchase documents pick from.")
class DocumentMasterController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    private static final String CODE_MESSAGE = "Use 1 to 10 letters or digits.";
    private static final String MOBILE_MESSAGE = "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.";
    private static final String COMMISSION_MESSAGE = "Enter a percent from 0 to 100, with up to 2 decimals.";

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
    DocumentMasterPage listDocumentMasters(@PathVariable String kind,
            @RequestParam(required = false) @Size(max = 100) String q, @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(kind(kind), q, active, page, size);
    }

    @Operation(summary = "Add a master", description = "Fields the kind doesn't carry are ignored: code (salesmen, "
            + "payment-modes, agents), mobile (salesmen, transporters, agents), email and commissionPercent (salesmen, agents), gstin "
            + "(transporters, agents), pan (agents), body (terms-and-conditions). The name must be free ignoring case and extra spaces.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED) or SALES_MASTER_* field codes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_MASTER_KIND_UNKNOWN")
    @ApiResponse(responseCode = "409", description = "SALES_<KIND>_CODE_TAKEN, SALES_<KIND>_NAME_TAKEN")
    @PostMapping(path = "/{kind}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DocumentMaster> createDocumentMaster(@PathVariable String kind,
            @Valid @RequestBody NewDocumentMasterRequest r) {
        DocumentMaster m = service.create(kind(kind), change(r.code(), r.name(), r.mobile(), r.email(),
                r.commissionPercent(), r.gstin(), r.body(), true, 0, r.pan()));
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
    @PutMapping(path = "/{kind}/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DocumentMaster> updateDocumentMaster(@PathVariable String kind, @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DocumentMasterUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        DocumentMaster m = service.update(kind(kind), id, change(r.code(), r.name(), r.mobile(), r.email(),
                r.commissionPercent(), r.gstin(), r.body(), r.active(), version, r.pan()));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(m.version())).body(m);
    }

    private static MasterKind kind(String path) {
        return MasterKind.fromPath(path).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_MASTER_KIND_UNKNOWN", "This list doesn't exist."));
    }

    private static MasterChange change(String code, String name, String mobile, String email, String commission,
            String gstin, String body, boolean active, long version, String pan) {
        return new MasterChange(code, name, mobile, email, commission, gstin, body, active, version, pan);
    }

    /** Limits follow the tables (V202612074000); the service applies the per-kind limits (name length, required code). */
    record NewDocumentMasterRequest(
            @Size(max = 20) @Pattern(regexp = "\\s*[A-Za-z0-9]{0,10}\\s*", message = CODE_MESSAGE) String code,
            @NotBlank(message = "Enter a name.") @Size(max = 200) @Pattern(regexp = NO_CONTROL, message = "Remove special characters.") String name,
            @Size(max = 20) @Pattern(regexp = "[0-9+\\s-]*", message = MOBILE_MESSAGE) String mobile,
            @Size(max = 254) @Email(message = "Enter a valid email address.") String email,
            @Size(max = 10) @Pattern(regexp = "\\s*(\\d{1,3}(\\.\\d{1,2})?)?\\s*", message = COMMISSION_MESSAGE) String commissionPercent,
            @Size(max = 20) String gstin,
            @Size(max = 2000, message = "Keep it under 2000 characters.") String body,
            @Size(max = 20) String pan) {
    }

    record DocumentMasterUpdateRequest(
            @Size(max = 20) @Pattern(regexp = "\\s*[A-Za-z0-9]{0,10}\\s*", message = CODE_MESSAGE) String code,
            @NotBlank(message = "Enter a name.") @Size(max = 200) @Pattern(regexp = NO_CONTROL, message = "Remove special characters.") String name,
            @Size(max = 20) @Pattern(regexp = "[0-9+\\s-]*", message = MOBILE_MESSAGE) String mobile,
            @Size(max = 254) @Email(message = "Enter a valid email address.") String email,
            @Size(max = 10) @Pattern(regexp = "\\s*(\\d{1,3}(\\.\\d{1,2})?)?\\s*", message = COMMISSION_MESSAGE) String commissionPercent,
            @Size(max = 20) String gstin,
            @Size(max = 2000, message = "Keep it under 2000 characters.") String body,
            @NotNull Boolean active,
            @Size(max = 20) String pan) {
    }
}
