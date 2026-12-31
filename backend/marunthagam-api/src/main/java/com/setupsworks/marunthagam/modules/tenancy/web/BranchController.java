package com.setupsworks.marunthagam.modules.tenancy.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.domain.Licence;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchAdminService;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchAdminService.BranchInput;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchAdminService.BranchOptions;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchAdminService.BranchPage;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchAdminService.BranchSettingsView;
import com.setupsworks.marunthagam.modules.tenancy.service.BranchAdminService.LicenceInput;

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
import org.springframework.validation.annotation.Validated;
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
 * Branch settings (/admin/branches, PLT-03). Permissions are checked in the service ({@code tenancy.branch.view} /
 * {@code .manage}); the tenant comes from the token only. A branch's state is its firm's, so it isn't sent.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/branches", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Branches", description = "Shops and warehouses: name, code, address, contact and their own licences.")
class BranchController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    private static final String PIN = "[1-9][0-9]{5}";

    private final BranchAdminService service;

    BranchController(BranchAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Branches (page envelope)", description = "Head office first, then in the order they were "
            + "added. Each item has its firm and its own licences.")
    @ApiResponse(responseCode = "200", description = "One page of branches")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BranchPage listBranches(@RequestParam(required = false) UUID companyId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(companyId, page, size);
    }

    @Operation(summary = "Choices for the branch form", description = "The business's firms and the kinds of licence.")
    @ApiResponse(responseCode = "200", description = "Firms and licence kinds")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    BranchOptions branchOptions() {
        return service.options();
    }

    @Operation(summary = "Add a branch", description = "Goes to one of the business's active firms and takes its "
            + "state. The code is unique in the business.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TENANCY_FIRM_NOT_FOUND")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TENANCY_BRANCH_CODE_TAKEN, TENANCY_FIRM_INACTIVE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BranchSettingsView> createBranch(@Valid @RequestBody NewBranchRequest r) {
        BranchSettingsView v = service.create(r.companyId(), input(r));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Change a branch (whole set of values)", description = "If-Match: its version. Its firm and "
            + "head-office flag can't change. Saving without changes keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_BRANCH_NOT_FOUND (also another business's branch)")
    @ApiResponse(responseCode = "409", description = "TENANCY_BRANCH_CODE_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BranchSettingsView> updateBranch(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BranchSettingsRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        BranchSettingsView v = service.update(id, input(r), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Switch a branch off or on", description = "If-Match: its version. Off: only when it holds no "
            + "stock and has nothing open; it then takes no new documents and its history stays.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, or the plan has no room for one more branch")
    @ApiResponse(responseCode = "404", description = "TENANCY_BRANCH_NOT_FOUND (also another business's branch)")
    @ApiResponse(responseCode = "409", description = "TENANCY_BRANCH_IN_USE, TENANCY_BRANCH_IS_HEAD_OFFICE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BranchSettingsView> setBranchStatus(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BranchStatusRequest r) {
        BranchSettingsView v = service.setActive(id, r.active(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    @Operation(summary = "Set the branch's own licences (whole set)", description = "If-Match: its version. A kind "
            + "left out is removed. Drug licences need a future expiry; FSSAI is 14 digits.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, TENANCY_LICENCE_EXPIRY_REQUIRED, "
            + "TENANCY_LICENCE_EXPIRED, TENANCY_FSSAI_INVALID, TENANCY_LICENCE_DUPLICATE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_BRANCH_NOT_FOUND (also another business's branch)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}/licences", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BranchSettingsView> saveLicences(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BranchLicencesRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        List<LicenceInput> list = r.licences().stream()
                .map(l -> new LicenceInput(l.kind(), l.number().trim(), l.validTo())).toList();
        BranchSettingsView v = service.saveLicences(id, list, version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }

    private static BranchInput input(BranchSettingsRequest r) {
        return new BranchInput(r.name().trim(), r.code(), r.addressLine1().trim(), blankToNull(r.addressLine2()),
                r.pin(), r.city().trim(), blankToNull(r.district()),
                r.phone() == null || r.phone().isBlank() ? null : "+91" + r.phone(),
                r.email() == null || r.email().isBlank() ? null : r.email().trim().toLowerCase(Locale.ROOT));
    }

    private static BranchInput input(NewBranchRequest r) {
        return input(r.branch());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Limits follow branch (V202611262300, V202612073000); the same formats as onboarding's BranchSettingsRequest. */
    record BranchSettingsRequest(
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String name,
            @NotBlank @Pattern(regexp = "[A-Z0-9]{1,10}", message = "1-10 capital letters or digits") String code,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String addressLine1,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String addressLine2,
            @NotBlank @Pattern(regexp = PIN, message = "must be 6 digits, not starting with 0") String pin,
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String city,
            @Size(max = 100) @Pattern(regexp = NO_CONTROL) String district,
            @Pattern(regexp = "|[6-9][0-9]{9}", message = "must be 10 digits starting with 6-9") String phone,
            @Email @Size(max = 254) String email) {
    }

    record BranchStatusRequest(@NotNull Boolean active) {
    }

    record NewBranchRequest(@NotNull UUID companyId, @NotNull @Valid BranchSettingsRequest branch) {
    }

    record BranchLicenceRequest(@NotNull Licence.Kind kind,
            @NotBlank @Size(min = 3, max = 40) @Pattern(regexp = NO_CONTROL) String number, LocalDate validTo) {
    }

    record BranchLicencesRequest(@NotNull @Size(max = 4) List<@Valid @NotNull BranchLicenceRequest> licences) {
    }
}
