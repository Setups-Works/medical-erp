package com.setupsworks.marunthagam.modules.developer.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.developer.service.ApiKeyService;
import com.setupsworks.marunthagam.modules.developer.service.ApiKeyService.KeyInput;
import com.setupsworks.marunthagam.modules.developer.service.ApiKeyService.KeyList;
import com.setupsworks.marunthagam.modules.developer.service.ApiKeyService.KeySecret;
import com.setupsworks.marunthagam.modules.developer.service.ApiKeyService.KeyView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API keys of a business (ADM-12). */
@RestController
@RequestMapping(path = "/api/v1/api-keys", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "API keys", description = "Keys that let other programs use this business's data, and what each may open.")
class ApiKeyController {

    @Schema(name = "ApiKeyRequest")
    record KeyRequest(
            @NotBlank(message = "Give the key a name.") @Size(max = 80, message = "Use up to 80 characters.") @Pattern(regexp = "^[^\\p{Cntrl}]*$", message = "Remove special characters.") String name,
            @NotEmpty(message = "Choose at least one thing the key may do.") @Size(max = 50) List<@NotNull @Size(max = 40) String> scopes,
            @Min(value = 1, message = "Enter at least 1 call a minute.") Integer requestsPerMinute,
            @Size(max = 20, message = "Enter up to 20 addresses.") List<@NotNull @Size(max = 50) String> allowedIps,
            LocalDate expiresOn) {

        KeyInput toInput() {
            return new KeyInput(name, scopes, requestsPerMinute, allowedIps, expiresOn);
        }
    }

    private final ApiKeyService service;

    ApiKeyController(ApiKeyService service) {
        this.service = service;
    }

    @Operation(operationId = "listApiKeys", summary = "Keys with their use in the last 30 days, and what a key can be allowed")
    @GetMapping
    KeyList list() {
        return service.list();
    }

    @Operation(operationId = "createApiKey", summary = "Make a key", description = "The secret is in this answer only.")
    @ApiResponse(responseCode = "201", description = "Made")
    @ApiResponse(responseCode = "400", description = "DEVELOPER_SCOPE_UNKNOWN, DEVELOPER_RATE_INVALID, DEVELOPER_EXPIRY_PAST, DEVELOPER_ADDRESS_INVALID")
    @ApiResponse(responseCode = "403", description = "DEVELOPER_SCOPE_NOT_YOURS")
    @ApiResponse(responseCode = "409", description = "DEVELOPER_KEY_NAME_TAKEN, DEVELOPER_KEY_LIMIT")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    KeySecret create(@Valid @RequestBody KeyRequest r) {
        return service.create(r.toInput());
    }

    @Operation(operationId = "updateApiKey", summary = "Change a key's name, access, limits or expiry")
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, DEVELOPER_KEY_NAME_TAKEN, DEVELOPER_KEY_REVOKED")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    KeyView update(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody KeyRequest r) {
        return service.update(id, Versions.fromIfMatch(ifMatch), r.toInput());
    }

    @Operation(operationId = "renewApiKeySecret", summary = "Make a new secret; the old one works a while longer")
    @ApiResponse(responseCode = "200", description = "The new secret, in this answer only")
    @ApiResponse(responseCode = "409", description = "DEVELOPER_KEY_REVOKED")
    @PostMapping("/{id}/renew")
    KeySecret renew(@PathVariable UUID id) {
        return service.renew(id);
    }

    @Operation(operationId = "revokeApiKey", summary = "Stop a key at once and for good")
    @PostMapping("/{id}/revoke")
    KeyView revoke(@PathVariable UUID id) {
        return service.revoke(id);
    }
}
