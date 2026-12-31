package com.setupsworks.marunthagam.modules.compliance.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.dto.request.PharmacistRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PharmacistResponse;
import com.setupsworks.marunthagam.modules.compliance.service.PharmacistService;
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

/** Pharmacist master (/compliance/pharmacists, CMP-04). Permission checked here; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/pharmacists", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.pharmacist.view")
@Tag(name = "Pharmacists", description = "The registered pharmacists a pharmacy authorises (CMP-04).")
class PharmacistController {

    private final PharmacistService service;

    PharmacistController(PharmacistService service) {
        this.service = service;
    }

    @Operation(operationId = "listPharmacists", summary = "Pharmacists by name (page envelope)",
            description = "q (2+ characters) finds names and registration numbers containing it; status = ACTIVE "
                    + "(default), INACTIVE or ALL; branchId keeps that branch's pharmacists and those working at every "
                    + "branch. summary counts the searched, branch-filtered list whatever the status.")
    @ApiResponse(responseCode = "200", description = "One page of pharmacists")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_SEARCH_TOO_SHORT, COMPLIANCE_PHARMACIST_STATUS_INVALID, "
            + "COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PharmacistPageResponse listPharmacists(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 10) String status,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, status, branchId, page, size);
    }

    @Operation(operationId = "getPharmacistOptions", summary = "Choices for the pharmacist form",
            description = "The states (for the council), the tenant's branches and the limits.")
    @ApiResponse(responseCode = "200", description = "The choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    PharmacistOptionsResponse getPharmacistOptions() {
        return service.options();
    }

    @Operation(operationId = "getPharmacist", summary = "One pharmacist")
    @ApiResponse(responseCode = "200", description = "The pharmacist; ETag = its version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PHARMACIST_NOT_FOUND (also another tenant's)")
    @GetMapping("/{id}")
    ResponseEntity<PharmacistResponse> getPharmacist(@PathVariable UUID id) {
        PharmacistResponse p = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    @Operation(operationId = "createPharmacist", summary = "Add a pharmacist",
            description = "Name, registration number and state council are required; the registration must be free "
                    + "for that council. Branch (null = all branches), qualification, mobile, valid-until date and "
                    + "notes are optional. The valid-until date is a record only and never blocks anything.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_PHARMACIST_REQUIRED, COMPLIANCE_STATE_UNKNOWN, "
            + "COMPLIANCE_BRANCH_UNAVAILABLE, COMPLIANCE_PHARMACIST_DATE_INVALID")
    @RequiresPermission("compliance.pharmacist.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PharmacistResponse> createPharmacist(@Valid @RequestBody PharmacistRequest request) {
        PharmacistResponse p = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    @Operation(operationId = "changePharmacist", summary = "Change a pharmacist (whole set of values)",
            description = "If-Match: its version. Saving without changes keeps the version. Never deleted: make the "
                    + "pharmacist inactive (active = false) and reactivate the same way.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PHARMACIST_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_PHARMACIST_REQUIRED, COMPLIANCE_STATE_UNKNOWN, "
            + "COMPLIANCE_BRANCH_UNAVAILABLE, COMPLIANCE_PHARMACIST_DATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("compliance.pharmacist.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PharmacistResponse> changePharmacist(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PharmacistRequest request) {
        PharmacistResponse p = service.update(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }
}
