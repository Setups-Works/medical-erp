package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.Locale;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.domain.Tenant;
import com.setupsworks.marunthagam.modules.tenancy.service.CompanyProfileService;
import com.setupsworks.marunthagam.modules.tenancy.service.CompanyProfileService.CompanyProfileInput;
import com.setupsworks.marunthagam.modules.tenancy.service.CompanyProfileService.CompanyProfileOptions;
import com.setupsworks.marunthagam.modules.tenancy.service.CompanyProfileService.CompanyProfileView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Company profile (/admin/company): the business name, business profile and the main firm's legal name, address and
 * contact. Permissions are checked in the service ({@code tenancy.company.view} / {@code .manage}); the tenant comes
 * from the token only. Field formats are the same as the firm and onboarding forms.
 */
@RestController
@RequestMapping(path = "/api/v1/company-profile", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Company profile", description = "The business's own details, changed after set-up.")
class CompanyProfileController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";

    private final CompanyProfileService service;

    CompanyProfileController(CompanyProfileService service) {
        this.service = service;
    }

    @Operation(summary = "The company profile", description = "Editable values, the main firm's locked registration "
            + "(type, GSTIN, PAN, state) and a version for If-Match.")
    @ApiResponse(responseCode = "200", description = "The profile; ETag = its version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_COMPANY_NOT_FOUND (set-up not finished)")
    @GetMapping
    ResponseEntity<CompanyProfileView> get() {
        CompanyProfileView v = service.get();
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Choices for the profile form", description = "Business types, branch counts, catalogue "
            + "sizes, current software and languages, from the platform lists.")
    @ApiResponse(responseCode = "200", description = "Choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    CompanyProfileOptions options() {
        return service.options();
    }

    @Operation(summary = "Change the company profile (whole set of values)", description = "If-Match: its version. "
            + "The registration of the main firm can't change here. Saving without changes keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TENANCY_OPTION_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_COMPANY_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CompanyProfileView> update(@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CompanyProfileRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        CompanyProfileView v = service.update(new CompanyProfileInput(r.businessName().trim(),
                new Tenant.BusinessProfile(r.businessType(), r.branchCount(), r.catalogueSize(), r.currentSoftware(),
                        r.language()),
                r.legalName().trim(), blankToNull(r.tradeName()), r.addressLine1().trim(),
                blankToNull(r.addressLine2()), r.pin(), r.city().trim(), blankToNull(r.district()),
                r.phone() == null || r.phone().isBlank() ? null : "+91" + r.phone(),
                r.email() == null || r.email().isBlank() ? null : r.email().trim().toLowerCase(Locale.ROOT)), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Limits follow tenant (ck_tenant_name) and company (V202611262300): same formats as the firm form. */
    record CompanyProfileRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String businessName,
            @NotBlank @Size(max = 50) String businessType,
            @NotBlank @Size(max = 50) String branchCount,
            @NotBlank @Size(max = 50) String catalogueSize,
            @NotBlank @Size(max = 50) String currentSoftware,
            @NotBlank @Size(max = 50) String language,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String legalName,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String tradeName,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String addressLine1,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String addressLine2,
            @NotBlank @Pattern(regexp = "[1-9][0-9]{5}", message = "must be 6 digits, not starting with 0") String pin,
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String city,
            @Size(max = 100) @Pattern(regexp = NO_CONTROL) String district,
            @Pattern(regexp = "|[6-9][0-9]{9}", message = "must be 10 digits starting with 6-9") String phone,
            @Email @Size(max = 254) String email) {
    }
}
