package com.setupsworks.marunthagam.modules.identity.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.identity.service.SecurityCentreService;
import com.setupsworks.marunthagam.modules.identity.service.SecurityCentreService.Centre;
import com.setupsworks.marunthagam.modules.identity.service.SecurityCentreService.EventPage;
import com.setupsworks.marunthagam.modules.identity.service.SecurityCentreService.PolicyRequest;
import com.setupsworks.marunthagam.modules.identity.service.SecurityCentreService.PolicyView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Tenant security centre (/admin/security-center, SEC-12). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/security-centre", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Security centre", description = "Security score, passkey coverage, administrators, sessions, devices, risky events and the security policy.")
class SecurityCentreController {

    private final SecurityCentreService service;

    SecurityCentreController(SecurityCentreService service) {
        this.service = service;
    }

    @Operation(operationId = "getSecurityCentre", summary = "The score, coverage, administrators, live sessions, devices, latest events and policy", description = "Needs security.centre.view.")
    @GetMapping
    Centre centre() {
        return service.centre();
    }

    @Operation(operationId = "listSecurityEvents", summary = "Risky events, newest first", description = "Needs security.centre.view. New device, new network, passkey checks, passkeys added or removed, sessions ended.")
    @GetMapping("/events")
    EventPage events(@RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.events(page, size);
    }

    @Operation(operationId = "endSecuritySession", summary = "Sign one live session out", description = "Needs security.centre.manage. The session id is the one in the centre's list.")
    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void endSession(@PathVariable UUID id) {
        service.endSession(id);
    }

    @Operation(operationId = "getSecurityPolicy", summary = "The security policy (defaults when none is saved)", description = "Needs security.centre.view.")
    @GetMapping("/policy")
    PolicyView policy() {
        return service.policy();
    }

    @Operation(operationId = "saveSecurityPolicy", summary = "Change the alerts and the passkey check for risky sign-ins", description = "Needs security.centre.manage. First save: no If-Match; later: If-Match = version. The passkey check needs passkeys set up on the server.")
    @PutMapping(path = "/policy", consumes = MediaType.APPLICATION_JSON_VALUE)
    PolicyView savePolicy(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody PolicyRequest request) {
        return service.savePolicy(ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), request);
    }
}
