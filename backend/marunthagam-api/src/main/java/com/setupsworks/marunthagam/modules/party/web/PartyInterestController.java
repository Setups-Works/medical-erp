package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.PartyInterestService;
import com.setupsworks.marunthagam.modules.party.service.PartyInterestService.InterestView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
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

/** Interest on overdue of one supplier or customer (PTY-29). Permissions in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/parties/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party interest", description = "Interest rate and basis on overdue payments.")
class PartyInterestController {

    /** Both or neither: an empty or missing pair clears the interest. */
    @Schema(name = "PartyInterestRequest")
    record PartyInterestRequest(@Size(max = 9) String ratePct, @Size(max = 50) String basis) {
    }

    private final PartyInterestService service;

    PartyInterestController(PartyInterestService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyInterest", summary = "Interest on overdue", description = "ETag = the party's version.")
    @ApiResponse(responseCode = "200", description = "The interest and the basis options; enabled says whether the tenant setting is on")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also a doctor or another tenant's party)")
    @GetMapping("/interest")
    ResponseEntity<InterestView> getPartyInterest(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(operationId = "setPartyInterest", summary = "Set the interest on overdue", description = "If-Match: the party's version.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PARTY_MERGED")
    @ApiResponse(responseCode = "422", description = "PARTY_INTEREST_OFF, PARTY_INTEREST_INCOMPLETE, PARTY_INTEREST_RATE_INVALID, PARTY_INTEREST_BASIS_INVALID")
    @PutMapping(path = "/interest", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<InterestView> setPartyInterest(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PartyInterestRequest r) {
        return tagged(service.set(id, r.ratePct(), r.basis(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<InterestView> tagged(InterestView v) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(v.version())).body(v);
    }
}
