package com.setupsworks.marunthagam.modules.platform.web;

import java.time.Duration;

import com.setupsworks.marunthagam.modules.platform.service.StatusService;
import com.setupsworks.marunthagam.modules.platform.service.StatusService.Page;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The public status page and the in-app banner (ADM-16): no sign-in, published notices only. */
@RestController
@RequestMapping(path = "/api/v1/public/status", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Status page", description = "Public service status; staff post incidents and maintenance.")
class PublicStatusController {

    private final StatusService service;

    PublicStatusController(StatusService service) {
        this.service = service;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "Service status, incidents and planned maintenance",
            description = "Public. Overall status, open incidents and running maintenance, upcoming maintenance, and recent history.")
    ResponseEntity<Page> serviceStatus() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic()).body(service.page());
    }
}
