package com.setupsworks.marunthagam.modules.tenancy.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.tenancy.service.StorePageService;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * OMN-01: a branch's published page. Its own class so the address with no sign-in is named as such (AgentGuardsTest);
 * the call is rate-limited per IP.
 */
@Tag(name = "Store page")
@RestController
@RequestMapping(path = "/api/v1/public/stores/{slug}", produces = MediaType.APPLICATION_JSON_VALUE)
class PublicStoreController {

    private final StorePageService service;

    PublicStoreController(StorePageService service) {
        this.service = service;
    }

    @SecurityRequirements
    @GetMapping
    StorePageService.Page getStorePage(@PathVariable String slug) {
        return service.page(slug);
    }
}
