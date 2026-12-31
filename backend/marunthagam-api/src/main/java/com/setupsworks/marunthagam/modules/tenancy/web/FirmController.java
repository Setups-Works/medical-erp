package com.setupsworks.marunthagam.modules.tenancy.web;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.service.FirmService;
import com.setupsworks.marunthagam.modules.tenancy.service.FirmService.FirmInput;
import com.setupsworks.marunthagam.modules.tenancy.service.FirmService.FirmOptions;
import com.setupsworks.marunthagam.modules.tenancy.service.FirmService.FirmPage;
import com.setupsworks.marunthagam.modules.tenancy.service.FirmService.FirmView;
import com.setupsworks.marunthagam.modules.tenancy.service.FirmService.NewFirm;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * Firms (/admin/firms, PLT-02): the companies of the business, each with its own GSTIN and edition. Permissions are
 * checked in the service ({@code tenancy.firm.view} / {@code .manage}); the tenant comes from the token only. Field
 * formats follow VALIDATION_AND_BUSINESS_RULES.md §4, the same as onboarding's company step.
 */
@RestController
@RequestMapping(path = "/api/v1/firms", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Firms", description = "The companies (GST registrations) of one business: add, change, switch off.")
class FirmController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    private static final String PIN = "[1-9][0-9]{5}";

    private final FirmService service;

    FirmController(FirmService service) {
        this.service = service;
    }

    @Operation(summary = "Firms (page envelope)", description = "The main firm first, then in the order they were added.")
    @ApiResponse(responseCode = "200", description = "The business's firms")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    FirmPage listFirms() {
        return service.list();
    }

    @Operation(summary = "Choices for the firm form", description = "Registration types (and whether each needs a "
            + "GSTIN), states, editions and the month the financial year starts.")
    @ApiResponse(responseCode = "200", description = "Choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    FirmOptions firmOptions() {
        return service.options();
    }

    @Operation(summary = "Add a firm", description = "GSTIN check character, state = GSTIN state, PAN = GSTIN "
            + "characters 3-12, GSTIN unique in the business. The firm starts its own books (financial year and books "
            + "start date).")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TENANCY_GSTIN_INVALID, "
            + "TENANCY_GSTIN_STATE_MISMATCH, TENANCY_PAN_GSTIN_MISMATCH, TENANCY_GSTIN_REQUIRED, "
            + "TENANCY_GSTIN_NOT_ALLOWED, TENANCY_STATE_UNKNOWN, TENANCY_OPTION_INVALID, TENANCY_FY_START_INVALID, "
            + "TENANCY_BOOKS_START_OUTSIDE_FY")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TENANCY_FIRM_GSTIN_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FirmView> createFirm(@Valid @RequestBody NewFirmRequest r) {
        FirmView v = service.create(new NewFirm(input(r.firm()), r.financialYearStart(), r.booksStartDate()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Change a firm (whole set of values)", description = "If-Match: its version. The registration "
            + "(type, GSTIN, PAN, state) of the main firm or of a firm that has a GSTIN can't change; a state can't "
            + "change while the firm has branches. Saving without changes keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TENANCY_GSTIN_*, "
            + "TENANCY_STATE_UNKNOWN, TENANCY_OPTION_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_FIRM_NOT_FOUND (also another business's firm)")
    @ApiResponse(responseCode = "409", description = "TENANCY_FIRM_REGISTRATION_LOCKED, TENANCY_FIRM_HAS_BRANCHES, "
            + "TENANCY_FIRM_GSTIN_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FirmView> updateFirm(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FirmRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        FirmView v = service.update(id, input(r), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Switch a firm on or off", description = "If-Match: its version. Never deleted. The main "
            + "firm and a firm that has branches can't be switched off.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_FIRM_NOT_FOUND (also another business's firm)")
    @ApiResponse(responseCode = "409", description = "TENANCY_FIRM_PRIMARY, TENANCY_FIRM_HAS_BRANCHES, "
            + "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}/active", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FirmView> setActive(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FirmActiveRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        FirmView v = service.setActive(id, r.active(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    private static FirmInput input(FirmRequest r) {
        return new FirmInput(new Company.Details(r.registrationType(), blankToNull(r.gstin()), r.legalName().trim(),
                blankToNull(r.tradeName()), r.pan(), r.addressLine1().trim(), blankToNull(r.addressLine2()), r.pin(),
                r.city().trim(), blankToNull(r.district()), r.stateCode(),
                r.phone() == null || r.phone().isBlank() ? null : "+91" + r.phone(),
                r.email() == null || r.email().isBlank() ? null : r.email().trim().toLowerCase(Locale.ROOT)),
                r.edition());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Limits follow company (V202611262300, V202612073000); the same formats as onboarding's CompanyRequest. */
    record FirmRequest(
            @NotBlank @Size(max = 50) String registrationType,
            @Pattern(regexp = "|[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]", message = "is not a GSTIN")
            String gstin,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String legalName,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String tradeName,
            @NotBlank @Pattern(regexp = "[A-Z]{5}[0-9]{4}[A-Z]", message = "is not a PAN") String pan,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String addressLine1,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String addressLine2,
            @NotBlank @Pattern(regexp = PIN, message = "must be 6 digits, not starting with 0") String pin,
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String city,
            @Size(max = 100) @Pattern(regexp = NO_CONTROL) String district,
            @NotBlank @Pattern(regexp = "[0-9]{2}") String stateCode,
            @Pattern(regexp = "|[6-9][0-9]{9}", message = "must be 10 digits starting with 6-9") String phone,
            @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 20) String edition) {
    }

    record NewFirmRequest(@NotNull @Valid FirmRequest firm, @NotNull LocalDate financialYearStart,
            @NotNull LocalDate booksStartDate) {
    }

    record FirmActiveRequest(@NotNull Boolean active) {
    }
}
