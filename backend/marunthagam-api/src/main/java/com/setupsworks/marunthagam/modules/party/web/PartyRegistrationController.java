package com.setupsworks.marunthagam.modules.party.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyCreateRequest;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService.Created;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService.Detail;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService.NewLink;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService.Options;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService.Page;
import com.setupsworks.marunthagam.modules.party.service.PartyRegistrationService.PublicForm;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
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

/** Party self-registration (PTY-33): staff side under /api/v1/party-registrations, the party's side under /api/v1/public. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party registration links", description = "Send a link; the retailer or customer fills their details; staff approve before the party exists.")
class PartyRegistrationController {

    @Schema(name = "PartyRegistrationReasonRequest")
    record ReasonRequest(String reason) {
    }

    private final PartyRegistrationService service;

    PartyRegistrationController(PartyRegistrationService service) {
        this.service = service;
    }

    @Operation(operationId = "getPartyRegistrationOptions", summary = "Customer types for a link and what the person may do")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/api/v1/party-registrations/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listPartyRegistrations", summary = "Registration links, newest first",
            description = "Needs party.registration.view. status: SENT, PENDING (submitted, waiting for review), APPROVED, REJECTED, REVOKED or EXPIRED. counts are per status.")
    @ApiResponse(responseCode = "200", description = "One page with counts")
    @ApiResponse(responseCode = "400", description = "PARTY_REGISTRATION_STATUS_INVALID")
    @GetMapping("/api/v1/party-registrations")
    Page list(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, q, page, size);
    }

    @Operation(operationId = "getPartyRegistration", summary = "One link with what the party submitted")
    @ApiResponse(responseCode = "200", description = "The registration; ETag = version")
    @ApiResponse(responseCode = "404", description = "PARTY_REGISTRATION_NOT_FOUND")
    @GetMapping("/api/v1/party-registrations/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        return reply(service.get(id));
    }

    @Operation(operationId = "createPartyRegistration", summary = "Make a registration link",
            description = "Needs party.registration.manage. The link is in the answer and is never shown again (only its hash is kept). If an email address "
                    + "is given and mail is set up it is also emailed (emailed tells which). kind (a customer type) is optional and fixes the type on the form.")
    @ApiResponse(responseCode = "201", description = "Made; the link is in the body")
    @ApiResponse(responseCode = "400", description = "PARTY_REGISTRATION_INVALID, PARTY_REGISTRATION_EMAIL_INVALID, PARTY_REGISTRATION_KIND_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping(path = "/api/v1/party-registrations", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Created> create(@RequestBody NewLink request) {
        Created c = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/party-registrations/" + c.registration().id()))
                .header(HttpHeaders.ETAG, Versions.etag(c.registration().version())).body(c);
    }

    @Operation(operationId = "revokePartyRegistration", summary = "Switch a link off", description = "A link nobody has submitted through, or a submission not yet reviewed. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Revoked")
    @ApiResponse(responseCode = "409", description = "PARTY_REGISTRATION_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @PostMapping("/api/v1/party-registrations/{id}/revoke")
    ResponseEntity<Detail> revoke(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return reply(service.revoke(id, ifMatch));
    }

    @Operation(operationId = "approvePartyRegistration", summary = "Approve a submission: the customer is created",
            description = "Needs party.registration.manage and party.customer.create. Creates the customer through the Add customer path, so its rules decide "
                    + "(a bad GSTIN or a duplicate is refused with that page's error and the submission stays pending). If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Approved; partyId is the new customer")
    @ApiResponse(responseCode = "409", description = "PARTY_REGISTRATION_NOT_PENDING, COMMON_VERSION_CONFLICT, and the Add customer conflicts")
    @PostMapping("/api/v1/party-registrations/{id}/approve")
    ResponseEntity<Detail> approve(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return reply(service.approve(id, ifMatch));
    }

    @Operation(operationId = "rejectPartyRegistration", summary = "Reject a submission with a reason", description = "If-Match = version. The reason is 3 to 200 characters.")
    @ApiResponse(responseCode = "200", description = "Rejected")
    @ApiResponse(responseCode = "400", description = "PARTY_REGISTRATION_INVALID")
    @ApiResponse(responseCode = "409", description = "PARTY_REGISTRATION_NOT_PENDING, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/api/v1/party-registrations/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> reject(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody ReasonRequest request) {
        return reply(service.reject(id, request.reason(), ifMatch));
    }

    @Operation(operationId = "getPublicPartyRegistrationForm", summary = "The party's form (no sign-in; the link token is the key)",
            description = "Business name, who the link is for, a fixed customer type if any, and the option lists. Every reason a link doesn't work is the same 404.")
    @ApiResponse(responseCode = "200", description = "The form")
    @ApiResponse(responseCode = "404", description = "PARTY_REGISTRATION_LINK_INVALID (unknown, used, revoked or expired)")
    @GetMapping("/api/v1/public/party-registration/{token}")
    PublicForm form(@PathVariable String token) {
        return service.form(token);
    }

    @Operation(operationId = "submitPublicPartyRegistration", summary = "The party submits its details (once per link)",
            description = "Same body and field rules as Add customer. The details wait for staff approval; nothing is created yet.")
    @ApiResponse(responseCode = "204", description = "Received")
    @ApiResponse(responseCode = "400", description = "Field errors, PARTY_REGISTRATION_INVALID")
    @ApiResponse(responseCode = "404", description = "PARTY_REGISTRATION_LINK_INVALID")
    @PostMapping(path = "/api/v1/public/party-registration/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> submit(@PathVariable String token, @Valid @RequestBody PartyCreateRequest body) {
        service.submit(token, body);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<Detail> reply(Detail d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
