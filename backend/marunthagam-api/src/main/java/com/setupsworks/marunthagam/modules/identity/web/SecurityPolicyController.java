package com.setupsworks.marunthagam.modules.identity.web;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.identity.service.KeyRotationService;
import com.setupsworks.marunthagam.modules.identity.service.KeyRotationService.Result;
import com.setupsworks.marunthagam.modules.identity.service.KeyRotationService.Status;
import com.setupsworks.marunthagam.modules.identity.service.TenantSecurityPolicyService;
import com.setupsworks.marunthagam.modules.identity.service.TenantSecurityPolicyService.SaveRequest;
import com.setupsworks.marunthagam.modules.identity.service.TenantSecurityPolicyService.View;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tenant security policies and field protection (/admin/security, PLT-35, PLT-36). Permissions are checked in the services; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/security-policy", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Security policies", description = "Password rules, passkey-only roles, session limits, counter device binding, and how sensitive fields are protected.")
class SecurityPolicyController {

    private final TenantSecurityPolicyService policies;
    private final KeyRotationService keys;

    SecurityPolicyController(TenantSecurityPolicyService policies, KeyRotationService keys) {
        this.policies = policies;
        this.keys = keys;
    }

    @Operation(operationId = "getTenantSecurityPolicy", summary = "The business's security policies (the standard when none is saved)", description = "Needs security.policy.view.")
    @GetMapping
    View get() {
        return policies.get();
    }

    @Operation(operationId = "saveTenantSecurityPolicy", summary = "Change the security policies", description = "Needs security.policy.manage. First save: no If-Match; later: If-Match = version. A role can be required to use a passkey only if it can register one and passkeys are set up on the server.")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    View save(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody SaveRequest request) {
        return policies.save(ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch), request);
    }

    @Operation(operationId = "getDataProtection", summary = "Which sensitive fields are sealed, under which key, how many rows are behind, and the rotation history", description = "Needs security.policy.view.")
    @GetMapping("/data-protection")
    Status dataProtection() {
        return keys.status();
    }

    @Operation(operationId = "rotateKeys", summary = "Move the sealed fields under the active keys (and seal PAN kept as plain text)", description = "Needs security.keys.manage. Re-wraps each row's data key; the data is not re-encrypted.")
    @PostMapping("/data-protection/rotate")
    Result rotate() {
        return keys.rotate();
    }
}
