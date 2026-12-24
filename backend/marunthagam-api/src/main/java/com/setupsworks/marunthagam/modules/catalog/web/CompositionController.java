package com.setupsworks.marunthagam.modules.catalog.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.CompositionService;
import com.setupsworks.marunthagam.modules.catalog.service.CompositionService.Composition;
import com.setupsworks.marunthagam.modules.catalog.service.CompositionService.CompositionPage;
import com.setupsworks.marunthagam.modules.catalog.service.CompositionService.NewLineRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Compositions: salts with strength and unit (/masters/salts, CAT-15). Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/compositions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Compositions", description = "Salt + strength + unit sets, each stored once.")
class CompositionController {

    private final CompositionService service;

    CompositionController(CompositionService service) {
        this.service = service;
    }

    @Operation(summary = "Compositions, newest first (page envelope)",
            description = "q finds compositions with a salt whose name contains it; active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of compositions")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    CompositionPage listCompositions(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "Add a composition", description = "One line per salt (1 to 10, each salt once). The same "
            + "salts, strengths and units are never stored twice, in any order.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "CATALOG_COMPOSITION_LINES_INVALID, "
            + "CATALOG_COMPOSITION_DUPLICATE_SALT, CATALOG_COMPOSITION_UNIT_UNKNOWN, "
            + "CATALOG_COMPOSITION_STRENGTH_INVALID, CATALOG_SALT_INACTIVE, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_SALT_NOT_FOUND (also another tenant's salt)")
    @ApiResponse(responseCode = "409", description = "CATALOG_COMPOSITION_EXISTS")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Composition> createComposition(@Valid @RequestBody NewCompositionRequest r) {
        Composition c = service.create(r.lines().stream()
                .map(l -> new NewLineRequest(l.saltId(), l.strength(), l.unit())).toList());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Make a composition active or inactive", description = "If-Match: its version. The lines "
            + "can't be changed: add a new composition instead. Never deleted.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_COMPOSITION_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "CATALOG_COMPOSITION_SALT_INACTIVE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Composition> updateComposition(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CompositionStatusRequest r) {
        Composition c = service.setActive(id, r.active(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    /** Limits follow composition_line (V202612011600): strength above zero with up to 3 decimals (9 integer digits). */
    record NewCompositionRequest(@NotEmpty @Size(max = 10) List<@Valid CompositionLineRequest> lines) {
    }

    record CompositionLineRequest(
            @NotNull UUID saltId,
            @NotNull @DecimalMin(value = "0", inclusive = false, message = "Strength must be more than zero.")
            @Digits(integer = 9, fraction = 3, message = "Use up to 9 digits and 3 decimals.") BigDecimal strength,
            @NotBlank @Size(max = 50) String unit) {
    }

    record CompositionStatusRequest(@NotNull Boolean active) {
    }
}
