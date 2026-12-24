package com.setupsworks.marunthagam.modules.platform.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.platform.service.TrustCentreProperties;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping(path = "/api/v1/public/trust-centre", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Trust centre", description = "Public: security overview, VAPT status, DPA template and sub-processors.")
class TrustCentreController {

    private final TrustCentreProperties trust;

    TrustCentreController(TrustCentreProperties trust) {
        this.trust = trust;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "The trust centre")
    TrustCentreProperties getTrustCentre() {
        return trust;
    }
}
