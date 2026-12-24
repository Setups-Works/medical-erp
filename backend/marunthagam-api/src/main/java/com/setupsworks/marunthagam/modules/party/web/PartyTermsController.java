package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.PartyTermsService;
import com.setupsworks.marunthagam.modules.party.service.PartyTermsService.PartyTerms;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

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

/** A party's opening balance (PTY-10) and group (PTY-12). Permissions in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party terms", description = "Opening balance and customer group of one supplier or customer.")
class PartyTermsController {

    record OpeningBalanceRequest(@Size(max = 20) String amount, @Size(max = 2) String side) {
    }

    record PartyGroupRequest(UUID groupId) {
    }

    record PartyDiscountsRequest(@Size(max = 6) String discountPct, @Size(max = 6) String cashDiscountPct,
            @Size(max = 6) String specialDiscountPct, @Size(max = 6) String maxDiscountPct) {
    }

    private final PartyTermsService service;

    PartyTermsController(PartyTermsService service) {
        this.service = service;
    }

    @Operation(summary = "Opening balance and group", description = "ETag = the party's version.")
    @ApiResponse(responseCode = "200", description = "The terms")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also a doctor or another tenant's party)")
    @GetMapping("/terms")
    ResponseEntity<PartyTerms> getPartyTerms(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(summary = "Set or clear the opening balance", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/opening-balance", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PartyTerms> setOpeningBalance(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody OpeningBalanceRequest r) {
        return tagged(service.setOpening(id, r.amount(), r.side(), Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Put a customer in a group, or take them out", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/group", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PartyTerms> setPartyGroup(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyGroupRequest r) {
        return tagged(service.setGroup(id, r.groupId(), Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Set the default discounts documents copy", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "PARTY_DISCOUNT_INVALID")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/discounts", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PartyTerms> setPartyDiscounts(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyDiscountsRequest r) {
        return tagged(service.setDiscounts(id, r.discountPct(), r.cashDiscountPct(), r.specialDiscountPct(),
                r.maxDiscountPct(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<PartyTerms> tagged(PartyTerms t) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }
}
