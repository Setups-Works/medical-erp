package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.SaltService;
import com.setupsworks.marunthagam.modules.catalog.service.SaltService.Salt;
import com.setupsworks.marunthagam.modules.catalog.service.SaltService.SaltOptions;
import com.setupsworks.marunthagam.modules.catalog.service.SaltService.SaltPage;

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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The salt master (/masters/salts, CAT-15). Permissions are checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/salts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Salts", description = "The generic / salt master: active ingredients by name.")
class SaltController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";

    private final SaltService service;

    SaltController(SaltService service) {
        this.service = service;
    }

    @Operation(summary = "The units a strength can be given in")
    @ApiResponse(responseCode = "200", description = "The units")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    SaltOptions saltOptions() {
        return service.options();
    }

    @Operation(summary = "Salts by name (page envelope)",
            description = "q finds names containing it (names starting with it first); active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of salts")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    SaltPage listSalts(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "Add a salt", description = "Spaces are tidied; the same name in any case is refused.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_SALT_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Salt> createSalt(@Valid @RequestBody NewSaltRequest r) {
        Salt s = service.create(r.name());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Rename a salt or make it active / inactive", description = "If-Match: its version. "
            + "Saving without changes keeps the version. Never deleted.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_SALT_NOT_FOUND (also another tenant's salt)")
    @ApiResponse(responseCode = "409", description = "CATALOG_SALT_NAME_TAKEN, CATALOG_SALT_IN_ACTIVE_COMPOSITION, "
            + "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Salt> updateSalt(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SaltUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        Salt s = service.update(id, r.name(), r.active(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    /** Limits follow salt (V202612011600): name 1–150, no control characters. */
    record NewSaltRequest(@NotBlank @Size(max = 150) @Pattern(regexp = NO_CONTROL) String name) {
    }

    record SaltUpdateRequest(@NotBlank @Size(max = 150) @Pattern(regexp = NO_CONTROL) String name,
            @NotNull Boolean active) {
    }
}
