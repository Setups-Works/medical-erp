package com.setupsworks.marunthagam.modules.platform.web;

import com.setupsworks.marunthagam.modules.platform.service.AccessibilityStatementService;
import com.setupsworks.marunthagam.modules.platform.service.AccessibilityStatementService.Statement;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public accessibility statement (PLT-42). Public because anyone, signed in or not, may read it; it holds no
 * tenant data. Rate-limited per IP (meno.rate-limit.rules.accessibility-statement).
 */
@RestController
@RequestMapping(path = "/api/v1/public/accessibility", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Accessibility statement", description = "Public: what Marunthagam aims for, what is in place and what is not yet.")
class AccessibilityStatementController {

    private final AccessibilityStatementService service;

    AccessibilityStatementController(AccessibilityStatementService service) {
        this.service = service;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "The accessibility statement",
            description = "Contact, review date and response days are null when they are not set.")
    Statement statement() {
        return service.statement();
    }
}
