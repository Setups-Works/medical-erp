package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.dto.request.OpeningBalanceRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyDiscountsRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyGroupRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyTermsResponse;
import com.setupsworks.marunthagam.modules.party.service.PartyTermsService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A party's opening balance (PTY-10) and group (PTY-12). Permissions checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party terms", description = "Opening balance and customer group of one supplier or customer.")
class PartyTermsController {

    private final PartyTermsService service;

    PartyTermsController(PartyTermsService service) {
        this.service = service;
    }

    @Operation(summary = "Opening balance and group", description = "ETag = the party's version.")
    @ApiResponse(responseCode = "200", description = "The terms")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also a doctor or another tenant's party)")
    @GetMapping("/terms")
    @RequiresPermission({ "party.supplier.view", "party.customer.view" })
    ResponseEntity<PartyTermsResponse> getPartyTerms(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(summary = "Set or clear the opening balance", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/opening-balance", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("party.opening.manage")
    ResponseEntity<PartyTermsResponse> setOpeningBalance(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody OpeningBalanceRequest r) {
        return tagged(service.setOpening(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Put a customer in a group, or take them out", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/group", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("party.group.manage")
    ResponseEntity<PartyTermsResponse> setPartyGroup(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyGroupRequest r) {
        return tagged(service.setGroup(id, r.groupId(), Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Set the default discounts documents copy", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "PARTY_DISCOUNT_INVALID")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/discounts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("party.discount.manage")
    ResponseEntity<PartyTermsResponse> setPartyDiscounts(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyDiscountsRequest r) {
        return tagged(service.setDiscounts(id, r, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<PartyTermsResponse> tagged(PartyTermsResponse t) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }
}
