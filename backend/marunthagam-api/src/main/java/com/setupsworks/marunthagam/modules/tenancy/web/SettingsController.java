package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.Map;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.service.SettingsPageService;
import com.setupsworks.marunthagam.modules.tenancy.service.SettingsPageService.SettingsPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
 * The Settings home page (/admin, PLT-13). Tenant from the token only; reading needs {@code tenancy.settings.view},
 * saving {@code tenancy.settings.manage} (both checked in the service).
 */
@RestController
@RequestMapping(path = "/api/v1/settings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Settings", description = "The business's stock, pricing and printing settings, grouped for the "
        + "Settings page. Labels, help, limits and options come from data.")
class SettingsController {

    private final SettingsPageService service;

    SettingsController(SettingsPageService service) {
        this.service = service;
    }

    @Operation(summary = "All settings, grouped, with the current value and what each one allows",
            description = "version covers every setting: send it back in If-Match when saving.")
    @ApiResponse(responseCode = "200", description = "Groups in display order; ETag = the settings version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ResponseEntity<SettingsPage> getSettings() {
        SettingsPage page = service.get();
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(page.version())).body(page);
    }

    @Operation(summary = "Change some settings", description = "Send only the keys to change, each value as text "
            + "(\"true\" / \"false\", a whole number, or an option code). Values equal to the current ones change "
            + "nothing: no new version and no audit entry. If-Match: the version from GET.")
    @ApiResponse(responseCode = "200", description = "The whole page again; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "TENANCY_SETTING_UNKNOWN, TENANCY_SETTING_INVALID (field = the "
            + "key), COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SettingsPage> saveSettings(
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody SaveSettingsRequest r) {
        SettingsPage page = service.save(r.values(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(page.version())).body(page);
    }

    /** Keys and values are checked against their definition by the service (a text setting is up to 1000 characters); here only the shape. */
    record SaveSettingsRequest(
            @NotNull @Size(max = 100) Map<@NotBlank @Size(max = 100) String, @NotNull @Size(max = 1000) String> values) {
    }
}
