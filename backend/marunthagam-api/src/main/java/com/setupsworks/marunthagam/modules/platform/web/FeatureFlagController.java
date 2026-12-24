package com.setupsworks.marunthagam.modules.platform.web;

import com.setupsworks.marunthagam.modules.platform.service.FeatureFlagService;
import com.setupsworks.marunthagam.modules.platform.service.FeatureFlagService.ResolvedFlags;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The flags as this business sees them (PLT-39). Any signed-in person; the tenant comes from the token. */
@RestController
@RequestMapping(path = "/api/v1/feature-flags", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Feature flags", description = "Which features Marunthagam has switched on for this business.")
class FeatureFlagController {

    private final FeatureFlagService service;

    FeatureFlagController(FeatureFlagService service) {
        this.service = service;
    }

    @Operation(summary = "My business's feature flags and release channel")
    @ApiResponse(responseCode = "200", description = "Channel (STABLE or EARLY_ACCESS) and every flag, on or off")
    @GetMapping
    ResolvedFlags myFeatureFlags() {
        return service.forMe();
    }
}
