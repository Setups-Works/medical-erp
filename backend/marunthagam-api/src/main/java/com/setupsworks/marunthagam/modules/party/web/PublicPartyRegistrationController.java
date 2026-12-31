package com.setupsworks.marunthagam.modules.party.web;

import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationFormResponse;
import com.setupsworks.marunthagam.modules.party.service.PublicPartyRegistrationService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The party's side of a registration link (PTY-33): no account and no permission, the link's token is the key. */
@RestController
@RequestMapping(path = "/api/v1/public/party-registration", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party registration links", description = "Send a link; the retailer or customer fills their details; staff approve before the party exists.")
class PublicPartyRegistrationController {

    private final PublicPartyRegistrationService service;

    PublicPartyRegistrationController(PublicPartyRegistrationService service) {
        this.service = service;
    }

    @Operation(operationId = "getPublicPartyRegistrationForm", summary = "The party's form (no sign-in; the link token is the key)",
            description = "Business name, who the link is for, a fixed customer type if any, and the option lists. Every reason a link doesn't work is the same 404.")
    @ApiResponse(responseCode = "200", description = "The form")
    @ApiResponse(responseCode = "404", description = "PARTY_REGISTRATION_LINK_INVALID (unknown, used, revoked or expired)")
    @GetMapping("/{token}")
    PartyRegistrationFormResponse form(@PathVariable String token) {
        return service.form(token);
    }

    @Operation(operationId = "submitPublicPartyRegistration", summary = "The party submits its details (once per link)",
            description = "Same body and field rules as Add customer. The details wait for staff approval; nothing is created yet.")
    @ApiResponse(responseCode = "204", description = "Received")
    @ApiResponse(responseCode = "400", description = "Field errors, PARTY_REGISTRATION_INVALID")
    @ApiResponse(responseCode = "404", description = "PARTY_REGISTRATION_LINK_INVALID")
    @PostMapping(path = "/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> submit(@PathVariable String token, @Valid @RequestBody PartyCreateRequest body) {
        service.submit(token, body);
        return ResponseEntity.noContent().build();
    }
}
