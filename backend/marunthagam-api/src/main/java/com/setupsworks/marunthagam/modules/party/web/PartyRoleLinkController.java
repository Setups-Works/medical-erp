package com.setupsworks.marunthagam.modules.party.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.dto.request.PartyRoleLinkRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRoleLinkResponse;
import com.setupsworks.marunthagam.modules.party.service.PartyRoleLinkService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A business that is both a customer and a supplier (PTY-25). Permissions checked here; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party role links", description = "Link a supplier and a customer that are the same business.")
class PartyRoleLinkController {

    private static final String MANAGE = "party.rolelink.manage";

    private final PartyRoleLinkService service;

    PartyRoleLinkController(PartyRoleLinkService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyRoleLink", summary = "The link a supplier or customer is in")
    @ApiResponse(responseCode = "200", description = "The link")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND, or PARTY_ROLE_LINK_NOT_FOUND when it has none")
    @GetMapping("/parties/{id}/role-link")
    @RequiresPermission({ "party.supplier.view", "party.customer.view" })
    PartyRoleLinkResponse getPartyRoleLink(@PathVariable UUID id) {
        return service.of(id);
    }

    @Operation(operationId = "createPartyRoleLink", summary = "Link a supplier and a customer that are the same business")
    @ApiResponse(responseCode = "201", description = "Linked")
    @ApiResponse(responseCode = "409", description = "PARTY_ROLE_LINK_EXISTS, PARTY_MERGED")
    @ApiResponse(responseCode = "422", description = "PARTY_ROLE_LINK_INACTIVE, PARTY_ROLE_LINK_GSTIN_DIFFERS")
    @PostMapping(path = "/party-role-links", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<PartyRoleLinkResponse> createPartyRoleLink(@Valid @RequestBody PartyRoleLinkRequest r) {
        PartyRoleLinkResponse v = service.create(r);
        return ResponseEntity.created(URI.create("/api/v1/party-role-links/" + v.id())).body(v);
    }

    @Operation(operationId = "removePartyRoleLink", summary = "Remove a link")
    @ApiResponse(responseCode = "204", description = "Removed")
    @DeleteMapping("/party-role-links/{id}")
    @RequiresPermission(MANAGE)
    ResponseEntity<Void> removePartyRoleLink(@PathVariable UUID id) {
        service.remove(id);
        return ResponseEntity.noContent().build();
    }
}
