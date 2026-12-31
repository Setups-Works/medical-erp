package com.setupsworks.marunthagam.modules.platform.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.repository.DisclosureStore.Credit;
import com.setupsworks.marunthagam.modules.platform.service.DisclosureCreditService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RestController;

/** The hall of fame (SEC-16), Marunthagam staff only: platform.security.view / .manage, checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/security/disclosure-credits", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Security disclosure", description = "Public policy and security.txt; staff manage the hall of fame.")
class DisclosureCreditController {

    record CreditRequest(
            @NotBlank(message = "Enter the reporter's name.") @Size(min = 2, max = 80, message = "Use 2 to 80 characters.") String reporterName,
            @Size(max = 200, message = "Keep the link under 200 characters.") String reporterLink,
            @NotBlank(message = "Enter what was found.") @Size(min = 3, max = 160, message = "Use 3 to 160 characters.") String title,
            @NotBlank(message = "Choose a severity.") @Size(max = 10) String severity,
            @NotNull(message = "Enter the day it was reported.") LocalDate reportedOn,
            LocalDate fixedOn,
            boolean published) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "DisclosureCreditList")
    record CreditList(List<Credit> items) {
    }

    private final DisclosureCreditService credits;

    DisclosureCreditController(DisclosureCreditService credits) {
        this.credits = credits;
    }

    @GetMapping
    @Operation(summary = "Hall-of-fame entries, published or not", description = "Marunthagam staff, platform.security.view. At most 200.")
    @ApiResponse(responseCode = "200", description = "The entries")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    CreditList listDisclosureCredits() {
        return new CreditList(credits.list());
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Record a reporter", description = "platform.security.manage. Publishing needs the day it was fixed.")
    @ApiResponse(responseCode = "201", description = "Created; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, SECURITY_SEVERITY_UNKNOWN, SECURITY_DATE_FUTURE, DISCLOSURE_FIXED_BEFORE_REPORTED, DISCLOSURE_FIX_REQUIRED, DISCLOSURE_LINK_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    ResponseEntity<Credit> createDisclosureCredit(@Valid @RequestBody CreditRequest r) {
        Credit c = credits.create(r.reporterName(), r.reporterLink(), r.title(), r.severity(), r.reportedOn(), r.fixedOn(), r.published());
        return versioned(HttpStatus.CREATED, c);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Change or publish a credit", description = "If-Match: the entry's version. Unpublish instead of deleting.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "DISCLOSURE_CREDIT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    ResponseEntity<Credit> updateDisclosureCredit(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CreditRequest r) {
        Credit c = credits.update(id, Versions.fromIfMatch(ifMatch), r.reporterName(), r.reporterLink(), r.title(),
                r.severity(), r.reportedOn(), r.fixedOn(), r.published());
        return versioned(HttpStatus.OK, c);
    }

    private static ResponseEntity<Credit> versioned(HttpStatus status, Credit c) {
        return ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }
}
