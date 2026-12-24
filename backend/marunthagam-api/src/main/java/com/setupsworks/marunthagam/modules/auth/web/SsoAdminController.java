package com.setupsworks.marunthagam.modules.auth.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.auth.service.SsoAdminService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PLT-33 / PLT-34: the owner's settings. */
@RestController
@RequestMapping(path = "/api/v1/admin/sso", produces = MediaType.APPLICATION_JSON_VALUE)
class SsoAdminController {

    record SsoSettingsInput(@NotBlank @Size(max = 4) String protocol, boolean enabled, boolean enforced, boolean justInTime, @Size(max = 50) String defaultRole,
            @Size(max = 50) List<@Size(max = 253) String> allowedDomains, @Size(max = 500) String oidcIssuer, @Size(max = 300) String oidcClientId,
            @Size(max = 1000) String oidcClientSecret, @Size(max = 500) String samlEntityId, @Size(max = 500) String samlSsoUrl, @Size(max = 8000) String samlCertificate) {
    }

    private final SsoAdminService service;

    SsoAdminController(SsoAdminService service) {
        this.service = service;
    }

    @GetMapping
    SsoAdminService.View read() {
        return service.read();
    }

    @PutMapping
    SsoAdminService.View save(@Valid @RequestBody SsoSettingsInput in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        Long version = ifMatch == null ? null : parse(ifMatch);
        return service.save(new SsoAdminService.Change(in.protocol(), in.enabled(), in.enforced(), in.justInTime(), in.defaultRole(), in.allowedDomains(), in.oidcIssuer(),
                in.oidcClientId(), in.oidcClientSecret(), in.samlEntityId(), in.samlSsoUrl(), in.samlCertificate()), version);
    }

    @PostMapping("/scim-tokens")
    @ResponseStatus(HttpStatus.CREATED)
    SsoAdminService.NewScimToken createToken() {
        return service.createScimToken();
    }

    @DeleteMapping("/scim-tokens/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id) {
        service.revokeScimToken(id);
    }

    private static Long parse(String ifMatch) {
        try {
            return Long.valueOf(ifMatch.replace("\"", "").replace("W/", "").trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }
}
