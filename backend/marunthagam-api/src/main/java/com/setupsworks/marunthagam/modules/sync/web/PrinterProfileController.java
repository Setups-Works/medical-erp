package com.setupsworks.marunthagam.modules.sync.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sync.service.PrinterProfileService;
import com.setupsworks.marunthagam.modules.sync.service.PrinterProfileService.NewPrinterProfile;
import com.setupsworks.marunthagam.modules.sync.service.PrinterProfileService.PrinterProfileChange;
import com.setupsworks.marunthagam.modules.sync.service.PrinterProfileService.PrinterProfilePage;
import com.setupsworks.marunthagam.modules.sync.service.PrinterProfileService.PrinterProfileView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * Printer profiles of a branch (DSK-03). Tenant from the token only. Reads need {@code sync.device.view}, writes
 * {@code sync.device.manage} (checked in the service). Paper sizes and the copies limit: {@code GET
 * /api/v1/sync/devices/options}.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/sync/printer-profiles", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Printer profiles", description = "How a branch prints a bill: paper size, copies, auto cut.")
class PrinterProfileController {

    /** 1-60 characters; no control characters. Spaces at the ends are trimmed by the service. */
    private static final String NAME = "[^\\p{Cntrl}]+";
    private static final String CODE = "[A-Z0-9_]+";

    private final PrinterProfileService profiles;

    PrinterProfileController(PrinterProfileService profiles) {
        this.profiles = profiles;
    }

    @Operation(summary = "Printer profiles by name (page envelope)", description = "Filter by branch and by active.")
    @GetMapping
    PrinterProfilePage listPrinterProfiles(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) Boolean active, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return profiles.list(branchId, active, page, size);
    }

    @Operation(summary = "Add a printer profile", description = "The name is unique among the branch's active "
            + "profiles, ignoring case. Paper size is an option from /api/v1/sync/devices/options.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), SYNC_DEVICE_BRANCH_INVALID, "
            + "SYNC_PRINTER_PAPER_SIZE_INVALID, SYNC_PRINTER_COPIES_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "SYNC_PRINTER_PROFILE_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PrinterProfileView> createPrinterProfile(@Valid @RequestBody PrinterProfileRequest r) {
        PrinterProfileView p = profiles
                .create(new NewPrinterProfile(r.branchId(), r.name(), r.paperSize(), r.copies(), r.autoCut()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    @Operation(summary = "Change a printer profile (whole set of values)", description = "If-Match: its version. "
            + "The branch can't change. A profile used by an active counter can't be made inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SYNC_PRINTER_PAPER_SIZE_INVALID, SYNC_PRINTER_COPIES_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SYNC_PRINTER_PROFILE_NOT_FOUND (also another tenant's profile)")
    @ApiResponse(responseCode = "409", description = "SYNC_PRINTER_PROFILE_NAME_TAKEN, SYNC_PRINTER_PROFILE_IN_USE, "
            + "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PrinterProfileView> updatePrinterProfile(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PrinterProfileUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        PrinterProfileView p = profiles.update(id,
                new PrinterProfileChange(r.name(), r.paperSize(), r.copies(), r.autoCut(), r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    record PrinterProfileRequest(
            @NotNull UUID branchId,
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME) String name,
            @NotBlank @Size(max = 50) @Pattern(regexp = CODE) String paperSize,
            @NotNull @Min(1) Integer copies,
            @NotNull Boolean autoCut) {
    }

    record PrinterProfileUpdateRequest(
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME) String name,
            @NotBlank @Size(max = 50) @Pattern(regexp = CODE) String paperSize,
            @NotNull @Min(1) Integer copies,
            @NotNull Boolean autoCut,
            @NotNull Boolean active) {
    }
}
