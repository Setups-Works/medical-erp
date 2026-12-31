package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Duration;

import com.setupsworks.marunthagam.modules.platform.service.DisclosureService;
import com.setupsworks.marunthagam.modules.platform.service.DisclosureService.Policy;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Responsible disclosure (SEC-16), public: the policy, the response times, the fix targets and the hall of fame. */
@RestController
@RequestMapping(path = "/api/v1/public/security-disclosure", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Security disclosure", description = "Public policy and security.txt; staff manage the hall of fame.")
class SecurityDisclosureController {

    private final DisclosureService service;

    SecurityDisclosureController(DisclosureService service) {
        this.service = service;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "The disclosure policy and the hall of fame",
            description = "Public. Contact is null until it is configured; the safe-harbour text is empty unless enabled.")
    ResponseEntity<Policy> disclosurePolicy() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic()).body(service.policy());
    }
}
