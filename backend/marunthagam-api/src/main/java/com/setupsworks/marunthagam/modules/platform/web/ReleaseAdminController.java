package com.setupsworks.marunthagam.modules.platform.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformChange;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformFlag;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformFlagOverride;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.DesktopRelease;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformTenant;
import com.setupsworks.marunthagam.modules.platform.service.ReleaseAdminService;
import com.setupsworks.marunthagam.modules.platform.service.ReleaseAdminService.PlatformReleaseOptions;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /platform/releases (PLT-39): feature flags, release channels, desktop rollout. Marunthagam staff only; needs
 * platform.release.view / .manage (checked in the service).
 */
@RestController
@Validated
@RequestMapping(path = "/api/v1/platform/releases", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform releases", description = "Marunthagam staff only (ADR-0020): feature flags, release channels and the "
        + "staged desktop rollout.")
class ReleaseAdminController {

    private static final String FLAG_CODE = "^[a-z][a-z0-9_.-]{2,59}$";
    private static final String APP_VERSION = "^[0-9]+\\.[0-9]+\\.[0-9]+(-[0-9A-Za-z.]+)?$";

    record FlagRequest(
            @NotBlank(message = "Enter a name.") @Size(max = 120, message = "Keep the name under 120 characters.") String name,
            @Size(max = 300, message = "Keep the description under 300 characters.") String description,
            @NotNull(message = "Choose on or off.") Boolean enabled,
            @NotNull(message = "Choose on or off.") Boolean earlyAccessEnabled) {
    }

    record CreateFlagRequest(
            @NotBlank(message = "Enter a code.") @Pattern(regexp = FLAG_CODE, message = "Use 3 to 60 lower-case letters, digits, dots, dashes or underscores, starting with a letter.") String code,
            @NotBlank(message = "Enter a name.") @Size(max = 120, message = "Keep the name under 120 characters.") String name,
            @Size(max = 300, message = "Keep the description under 300 characters.") String description,
            @NotNull(message = "Choose on or off.") Boolean enabled,
            @NotNull(message = "Choose on or off.") Boolean earlyAccessEnabled) {
    }

    record OverrideRequest(@NotNull(message = "Choose on or off.") Boolean enabled) {
    }

    record ChannelRequest(@NotBlank(message = "Choose a channel.") @Size(max = 20) String channel) {
    }

    record CreateReleaseRequest(
            @NotBlank(message = "Enter a version.") @Pattern(regexp = APP_VERSION, message = "Use a version like 1.4.0 or 1.4.0-beta.1.") @Size(max = 30) String appVersion,
            @NotBlank(message = "Choose a channel.") @Size(max = 20) String channel,
            @Size(max = 500, message = "Keep the notes under 500 characters.") String notes) {
    }

    record HaltRequest(
            @NotBlank(message = "Say why you are halting it.") @Size(min = 3, max = 200, message = "Use 3 to 200 characters.") String reason) {
    }

    record FlagList(List<PlatformFlag> items) {
    }

    record OverrideList(List<PlatformFlagOverride> items) {
    }

    record TenantList(List<PlatformTenant> items) {
    }

    record ReleaseList(List<DesktopRelease> items) {
    }

    record ChangeList(List<PlatformChange> items) {
    }

    private final ReleaseAdminService service;

    ReleaseAdminController(ReleaseAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Channels and rollout stages")
    @ApiResponse(responseCode = "200", description = "Channels and the rollout stages in order")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    PlatformReleaseOptions releaseOptions() {
        return service.options();
    }

    @Operation(summary = "Feature flags", description = "Each flag with how many businesses have an override.")
    @ApiResponse(responseCode = "200", description = "The flags, by code")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/flags")
    FlagList listFlags() {
        return new FlagList(service.flags());
    }

    @Operation(summary = "Create a feature flag")
    @ApiResponse(responseCode = "201", description = "Created; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, PLATFORM_FLAG_CODE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PLATFORM_FLAG_EXISTS")
    @PostMapping(path = "/flags", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PlatformFlag> createFlag(@Valid @RequestBody CreateFlagRequest r) {
        PlatformFlag f = service.createFlag(r.code(), r.name(), r.description(), r.enabled(), r.earlyAccessEnabled());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(f.version())).body(f);
    }

    @Operation(summary = "Change a feature flag", description = "If-Match: the flag's version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_FLAG_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/flags/{code}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PlatformFlag> updateFlag(@PathVariable @Pattern(regexp = FLAG_CODE) String code,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody FlagRequest r) {
        PlatformFlag f = service.updateFlag(code, Versions.fromIfMatch(ifMatch), r.name(), r.description(), r.enabled(),
                r.earlyAccessEnabled());
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(f.version())).body(f);
    }

    @Operation(summary = "Businesses with their own setting for a flag")
    @ApiResponse(responseCode = "200", description = "The overrides, by business name")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_FLAG_NOT_FOUND")
    @GetMapping("/flags/{code}/tenants")
    OverrideList listOverrides(@PathVariable @Pattern(regexp = FLAG_CODE) String code) {
        return new OverrideList(service.overrides(code));
    }

    @Operation(summary = "Turn a flag on or off for one business")
    @ApiResponse(responseCode = "204", description = "Saved")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_FLAG_NOT_FOUND, PLATFORM_TENANT_NOT_FOUND")
    @PutMapping(path = "/flags/{code}/tenants/{tenantId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setOverride(@PathVariable @Pattern(regexp = FLAG_CODE) String code, @PathVariable UUID tenantId,
            @Valid @RequestBody OverrideRequest r) {
        service.setOverride(code, tenantId, r.enabled());
    }

    @Operation(summary = "Remove a business's own setting for a flag")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_FLAG_NOT_FOUND, PLATFORM_TENANT_NOT_FOUND, "
            + "PLATFORM_OVERRIDE_NOT_FOUND")
    @DeleteMapping("/flags/{code}/tenants/{tenantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearOverride(@PathVariable @Pattern(regexp = FLAG_CODE) String code, @PathVariable UUID tenantId) {
        service.clearOverride(code, tenantId);
    }

    @Operation(summary = "Find businesses by name or code", description = "At most 20, newest first, with their channel.")
    @ApiResponse(responseCode = "200", description = "Matching businesses")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/tenants")
    TenantList findTenants(@RequestParam(required = false) @Size(max = 100) String q) {
        return new TenantList(service.tenants(q));
    }

    @Operation(summary = "Move a business to a release channel")
    @ApiResponse(responseCode = "200", description = "The business with its new channel")
    @ApiResponse(responseCode = "400", description = "PLATFORM_CHANNEL_UNKNOWN")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @PutMapping(path = "/tenants/{tenantId}/channel", consumes = MediaType.APPLICATION_JSON_VALUE)
    PlatformTenant setChannel(@PathVariable UUID tenantId, @Valid @RequestBody ChannelRequest r) {
        return service.setChannel(tenantId, r.channel());
    }

    @Operation(summary = "Desktop releases, newest first")
    @ApiResponse(responseCode = "200", description = "Releases with channel, stage and status")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/desktop-releases")
    ReleaseList listReleases() {
        return new ReleaseList(service.releases());
    }

    @Operation(summary = "List a desktop release", description = "Starts as DRAFT (nobody gets it yet).")
    @ApiResponse(responseCode = "201", description = "Created; ETag = version")
    @ApiResponse(responseCode = "400", description = "Field errors, PLATFORM_RELEASE_VERSION_INVALID, PLATFORM_CHANNEL_UNKNOWN")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "PLATFORM_RELEASE_EXISTS")
    @PostMapping(path = "/desktop-releases", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DesktopRelease> createRelease(@Valid @RequestBody CreateReleaseRequest r) {
        DesktopRelease rel = service.createRelease(r.appVersion(), r.channel(), r.notes());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(rel.version()))
                .body(rel);
    }

    @Operation(summary = "Move a release to its next rollout stage", description = "If-Match: the release's version.")
    @ApiResponse(responseCode = "200", description = "Moved; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_RELEASE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_RELEASE_NOT_ADVANCEABLE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/desktop-releases/{id}/advance")
    ResponseEntity<DesktopRelease> advanceRelease(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return versioned(service.advance(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Halt a rolling-out release", description = "If-Match: the release's version.")
    @ApiResponse(responseCode = "200", description = "Halted; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_RELEASE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_RELEASE_NOT_HALTABLE, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/desktop-releases/{id}/halt", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DesktopRelease> haltRelease(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody HaltRequest r) {
        return versioned(service.halt(id, Versions.fromIfMatch(ifMatch), r.reason()));
    }

    @Operation(summary = "Resume a halted release", description = "If-Match: the release's version.")
    @ApiResponse(responseCode = "200", description = "Resumed; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PLATFORM_RELEASE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PLATFORM_RELEASE_NOT_HALTED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/desktop-releases/{id}/resume")
    ResponseEntity<DesktopRelease> resumeRelease(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return versioned(service.resume(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Recent changes", description = "The last 50 changes made on this page, newest first.")
    @ApiResponse(responseCode = "200", description = "Who changed what, and when")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/changes")
    ChangeList listChanges() {
        return new ChangeList(service.changes());
    }

    private static ResponseEntity<DesktopRelease> versioned(DesktopRelease r) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }
}
