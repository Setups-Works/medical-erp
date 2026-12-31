package com.setupsworks.marunthagam.modules.sync.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sync.domain.PosLineColumn;
import com.setupsworks.marunthagam.modules.sync.service.CounterService;
import com.setupsworks.marunthagam.modules.sync.service.CounterService.CounterChange;
import com.setupsworks.marunthagam.modules.sync.service.CounterService.CounterPage;
import com.setupsworks.marunthagam.modules.sync.service.CounterService.CounterView;
import com.setupsworks.marunthagam.modules.sync.service.CounterService.NewCounter;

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
import org.hibernate.validator.constraints.UniqueElements;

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
 * Counters of a branch (DSK-03). Tenant from the token only. Reads need {@code sync.device.view} or
 * {@code sales.invoice.view}, writes need {@code sync.device.manage} (checked in the service). A device is assigned to a counter with
 * {@code PUT /api/v1/sync/devices/{id}/counter}.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/sync/counters", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Counters", description = "Billing points of a branch, each with an optional default printer profile.")
class CounterController {

    /** 1-60 characters; no control characters. Spaces at the ends are trimmed by the service. */
    private static final String NAME = "[^\\p{Cntrl}]+";

    private final CounterService counters;

    CounterController(CounterService counters) {
        this.counters = counters;
    }

    @Operation(summary = "Counters by name (page envelope)", description = "Filter by branch and by active.")
    @GetMapping
    CounterPage listCounters(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) Boolean active, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return counters.list(branchId, active, page, size);
    }

    @Operation(summary = "Add a counter", description = "The name is unique among the branch's active counters, "
            + "ignoring case. The printer profile is optional and must be an active profile of the same branch.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), SYNC_DEVICE_BRANCH_INVALID, "
            + "SYNC_PRINTER_PROFILE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "SYNC_COUNTER_NAME_TAKEN, SYNC_COUNTER_PRINTER_INACTIVE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CounterView> createCounter(@Valid @RequestBody CounterRequest r) {
        CounterView c = counters.create(new NewCounter(r.branchId(), r.name(), r.printerProfileId(),
                r.hasCashDrawer(), r.visibleLineColumns()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Change a counter (whole set of values)", description = "If-Match: its version. "
            + "The branch can't change. A counter with an active device can't be made inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, SYNC_PRINTER_PROFILE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SYNC_COUNTER_NOT_FOUND (also another tenant's counter)")
    @ApiResponse(responseCode = "409", description = "SYNC_COUNTER_NAME_TAKEN, SYNC_COUNTER_IN_USE, "
            + "SYNC_COUNTER_PRINTER_INACTIVE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CounterView> updateCounter(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CounterUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        CounterView c = counters.update(id,
                new CounterChange(r.name(), r.printerProfileId(), r.hasCashDrawer(), r.active(),
                        r.visibleLineColumns(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    record CounterRequest(
            @NotNull UUID branchId,
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME) String name,
            UUID printerProfileId,
            @NotNull Boolean hasCashDrawer,
            @Size(max = 7) @UniqueElements(message = "Choose each optional POS column at most once.")
            List<@NotNull PosLineColumn> visibleLineColumns) {
    }

    record CounterUpdateRequest(
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME) String name,
            UUID printerProfileId,
            @NotNull Boolean hasCashDrawer,
            @NotNull Boolean active,
            @Size(max = 7) @UniqueElements(message = "Choose each optional POS column at most once.")
            List<@NotNull PosLineColumn> visibleLineColumns) {
    }
}
