package com.setupsworks.marunthagam.modules.sync.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService.CounterAssignment;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService.DeviceChange;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService.DeviceOptions;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService.DevicePage;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService.DeviceView;
import com.setupsworks.marunthagam.modules.sync.service.DeviceService.NewDevice;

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
 * Devices (AUT-11, onboarding Devices step). Tenant from the token only. Reads need {@code sync.device.view}, writes
 * {@code sync.device.manage} (checked in the service). Sync push / pull (P5) lives under the same prefix later.
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/sync/devices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Devices", description = "Register a computer or counter to a branch; rename or retire it.")
class DeviceController {

    /** 1-60 characters; no control characters. Spaces at the ends are trimmed by the service. */
    private static final String NAME = "[^\\p{Cntrl}]+";

    private final DeviceService devices;

    DeviceController(DeviceService devices) {
        this.devices = devices;
    }

    @Operation(summary = "Branches to pick from, the paper sizes and the most copies a printer profile may ask for")
    @GetMapping("/options")
    DeviceOptions deviceOptions() {
        return devices.options();
    }

    @Operation(summary = "Devices, newest first (page envelope)")
    @GetMapping
    DevicePage listDevices(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return devices.list(page, size);
    }

    @Operation(summary = "Is this computer still registered and active?",
            description = "Any signed-in person of the business. A retired device's desktop app erases its local data.")
    @ApiResponse(responseCode = "200", description = "Active or retired")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND (also another tenant's device)")
    @GetMapping("/{id}/status")
    DeviceService.DeviceStatus deviceStatus(@PathVariable UUID id) {
        return devices.status(id);
    }

    record DeviceKeyRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 200) String publicKey) {
    }

    @Operation(summary = "Register the computer's signing key", description = "Base64 X.509 Ed25519 public key; replaces the earlier one.")
    @ApiResponse(responseCode = "204", description = "Stored")
    @ApiResponse(responseCode = "422", description = "SYNC_DEVICE_KEY_INVALID")
    @org.springframework.web.bind.annotation.PutMapping("/{id}/key")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void registerDeviceKey(@PathVariable UUID id, @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody DeviceKeyRequest body) {
        devices.registerKey(id, body.publicKey());
    }

    @Operation(summary = "Register a device", description = "Marks the onboarding Devices step done. The name is "
            + "unique among the branch's active devices, ignoring case.")
    @ApiResponse(responseCode = "201", description = "Registered; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), SYNC_DEVICE_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "SYNC_DEVICE_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DeviceView> registerDevice(@Valid @RequestBody DeviceRequest r) {
        DeviceView d = devices.register(new NewDevice(r.branchId(), r.name()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Rename or retire a device (whole set of values)", description = "If-Match: its version. "
            + "The branch can't change. A retired device is never deleted; make it active again to reuse it.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND (also another tenant's device)")
    @ApiResponse(responseCode = "409", description = "SYNC_DEVICE_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DeviceView> updateDevice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DeviceUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        DeviceView d = devices.update(id, new DeviceChange(r.name(), r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Assign a device to a counter, or take it off", description = "If-Match: its version. "
            + "counterId null takes the device off its counter. The counter must be an active counter of the device's "
            + "own branch; a retired device can't be assigned.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SYNC_COUNTER_INVALID (no such counter)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND (also another tenant's device)")
    @ApiResponse(responseCode = "409", description = "SYNC_COUNTER_INACTIVE, SYNC_DEVICE_RETIRED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "SYNC_COUNTER_BRANCH_MISMATCH")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}/counter", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DeviceView> assignCounter(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DeviceCounterRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        DeviceView d = devices.assignCounter(id, new CounterAssignment(r.counterId(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    record DeviceCounterRequest(UUID counterId) {
    }

    record DeviceRequest(
            @NotNull UUID branchId,
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME) String name) {
    }

    record DeviceUpdateRequest(
            @NotBlank @Size(max = 60) @Pattern(regexp = NAME) String name,
            @NotNull Boolean active) {
    }
}
