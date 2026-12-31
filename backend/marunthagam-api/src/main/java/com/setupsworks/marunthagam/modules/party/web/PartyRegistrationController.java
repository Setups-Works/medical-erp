package com.setupsworks.marunthagam.modules.party.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyRegistrationReasonRequest;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyRegistrationRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationCreatedResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationDetailResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationOptionsResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRegistrationPageResponse;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Party self-registration (PTY-33), the staff side; the party's is {@link PublicPartyRegistrationController}. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/party-registrations", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party registration links", description = "Send a link; the retailer or customer fills their details; staff approve before the party exists.")
class PartyRegistrationController {

    private static final String VIEW = "party.registration.view";
    private static final String MANAGE = "party.registration.manage";

    private final PartyRegistrationService service;

    PartyRegistrationController(PartyRegistrationService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyRegistrationOptions", summary = "Customer types for a link and what the person may do")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    @RequiresPermission(VIEW)
    PartyRegistrationOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listPartyRegistrations", summary = "Registration links, newest first",
            description = "Needs party.registration.view. status: SENT, PENDING (submitted, waiting for review), APPROVED, REJECTED, REVOKED or EXPIRED. counts are per status.")
    @ApiResponse(responseCode = "200", description = "One page with counts")
    @ApiResponse(responseCode = "400", description = "PARTY_REGISTRATION_STATUS_INVALID")
    @GetMapping
    @RequiresPermission(VIEW)
    PartyRegistrationPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, q, page, size);
    }

    @Operation(operationId = "getPartyRegistration", summary = "One link with what the party submitted")
    @ApiResponse(responseCode = "200", description = "The registration; ETag = version")
    @ApiResponse(responseCode = "404", description = "PARTY_REGISTRATION_NOT_FOUND")
    @GetMapping("/{id}")
    @RequiresPermission(VIEW)
    ResponseEntity<PartyRegistrationDetailResponse> get(@PathVariable UUID id) {
        return reply(service.get(id));
    }

    @Operation(operationId = "createPartyRegistration", summary = "Make a registration link",
            description = "Needs party.registration.manage. The link is in the answer and is never shown again (only its hash is kept). If an email address "
                    + "is given and mail is set up it is also emailed (emailed tells which). kind (a customer type) is optional and fixes the type on the form.")
    @ApiResponse(responseCode = "201", description = "Made; the link is in the body")
    @ApiResponse(responseCode = "400", description = "PARTY_REGISTRATION_INVALID, PARTY_REGISTRATION_EMAIL_INVALID, PARTY_REGISTRATION_KIND_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<PartyRegistrationCreatedResponse> create(@RequestBody PartyRegistrationRequest request) {
        PartyRegistrationCreatedResponse c = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/party-registrations/" + c.registration().id()))
                .header(HttpHeaders.ETAG, Versions.etag(c.registration().version())).body(c);
    }

    @Operation(operationId = "revokePartyRegistration", summary = "Switch a link off", description = "A link nobody has submitted through, or a submission not yet reviewed. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Revoked")
    @ApiResponse(responseCode = "409", description = "PARTY_REGISTRATION_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @PostMapping("/{id}/revoke")
    @RequiresPermission(MANAGE)
    ResponseEntity<PartyRegistrationDetailResponse> revoke(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return reply(service.revoke(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "approvePartyRegistration", summary = "Approve a submission: the customer is created",
            description = "Needs party.registration.manage and party.customer.create. Creates the customer through the Add customer path, so its rules decide "
                    + "(a bad GSTIN or a duplicate is refused with that page's error and the submission stays pending). If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Approved; partyId is the new customer")
    @ApiResponse(responseCode = "409", description = "PARTY_REGISTRATION_NOT_PENDING, COMMON_VERSION_CONFLICT, and the Add customer conflicts")
    @PostMapping("/{id}/approve")
    @RequiresPermission(MANAGE)
    ResponseEntity<PartyRegistrationDetailResponse> approve(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return reply(service.approve(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "rejectPartyRegistration", summary = "Reject a submission with a reason", description = "If-Match = version. The reason is 3 to 200 characters.")
    @ApiResponse(responseCode = "200", description = "Rejected")
    @ApiResponse(responseCode = "400", description = "PARTY_REGISTRATION_INVALID")
    @ApiResponse(responseCode = "409", description = "PARTY_REGISTRATION_NOT_PENDING, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<PartyRegistrationDetailResponse> reject(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody PartyRegistrationReasonRequest request) {
        return reply(service.reject(id, request.reason(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<PartyRegistrationDetailResponse> reply(PartyRegistrationDetailResponse d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
