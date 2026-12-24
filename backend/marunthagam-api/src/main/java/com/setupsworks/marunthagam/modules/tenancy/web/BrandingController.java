package com.setupsworks.marunthagam.modules.tenancy.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.tenancy.service.BrandingService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Branding")
@RestController
@RequestMapping(path = "/api/v1/branding", produces = MediaType.APPLICATION_JSON_VALUE)
class BrandingController {

    @Schema(name = "BrandingRequest")
    record Request(@Size(max = 280000) String logo, @Size(max = 7) String accent, @Size(max = 253) String customDomain,
            @Size(max = 500) String emailFooter, @Size(max = 200) String whatsappFooter) {
    }

    private final BrandingService service;

    BrandingController(BrandingService service) {
        this.service = service;
    }

    @GetMapping
    BrandingService.Branding getBranding() {
        return service.get();
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    BrandingService.Branding saveBranding(@Valid @RequestBody Request r) {
        return service.save(new BrandingService.Branding(r.logo(), r.accent(), r.customDomain(), r.emailFooter(),
                r.whatsappFooter()));
    }
}
