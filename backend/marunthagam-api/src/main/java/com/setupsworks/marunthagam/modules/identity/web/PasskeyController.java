package com.setupsworks.marunthagam.modules.identity.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.service.PasskeyService;
import com.setupsworks.marunthagam.modules.identity.service.PasskeyService.Options;
import com.setupsworks.marunthagam.modules.identity.service.PasskeyService.PasskeyList;
import com.setupsworks.marunthagam.modules.identity.service.PasskeyService.PasskeyView;
import com.setupsworks.marunthagam.modules.identity.service.PasskeyService.RegisterRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Passkeys (WebAuthn) for owners and administrators (SEC-13): a person's own. Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/security/passkeys", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Passkeys", description = "Register, list and remove your own passkeys.")
class PasskeyController {

    private final PasskeyService service;

    PasskeyController(PasskeyService service) {
        this.service = service;
    }

    @Operation(operationId = "listPasskeys", summary = "Your passkeys", description = "Needs security.passkey.manage. configured = false when the server has no site and origins set for passkeys.")
    @GetMapping
    PasskeyList list() {
        return service.list();
    }

    @Operation(operationId = "startPasskeyRegistration", summary = "The browser's options to register a new passkey", description = "Needs security.passkey.manage. Pass the answer to POST /api/v1/security/passkeys within the challenge's few minutes.")
    @PostMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "registerPasskey", summary = "Register the passkey the browser made", description = "Needs security.passkey.manage. A challenge is used once.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    PasskeyView register(@RequestBody RegisterRequest request) {
        return service.register(request);
    }

    @Operation(operationId = "removePasskey", summary = "Remove one of your passkeys", description = "Needs security.passkey.manage.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id) {
        service.remove(id);
    }
}
