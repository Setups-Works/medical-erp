package com.setupsworks.marunthagam.modules.approval.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.approval.service.ApprovalService;
import com.setupsworks.marunthagam.modules.approval.service.ApprovalService.Detail;
import com.setupsworks.marunthagam.modules.approval.service.ApprovalService.Options;
import com.setupsworks.marunthagam.modules.approval.service.ApprovalService.Page;
import com.setupsworks.marunthagam.modules.approval.service.ApprovalService.RuleRequest;
import com.setupsworks.marunthagam.modules.approval.service.ApprovalService.RuleView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Approval workflows (PLT-19): the requests waiting for someone, their decisions and the rules. Permissions are checked in the service. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/approvals", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Approvals", description = "A second person approves a document above a value before it is acted on.")
class ApprovalController {

    @Schema(name = "ApprovalNoteRequest")
    record NoteRequest(String note) {
    }

    private final ApprovalService service;

    ApprovalController(ApprovalService service) {
        this.service = service;
    }

    @Operation(operationId = "getApprovalOptions", summary = "Approval types, their rules and what the person may do", description = "Needs approval.request.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listApprovals", summary = "Approval requests, waiting ones first",
            description = "Needs approval.request.view. type (PURCHASE), status (PENDING, APPROVED, REJECTED, CANCELLED), decidedOn (a date: approved or rejected on that day, whatever the time zone of the caller), q (document number or summary). counts per status follow the type.")
    @ApiResponse(responseCode = "200", description = "One page with counts")
    @ApiResponse(responseCode = "400", description = "APPROVAL_TYPE_INVALID, APPROVAL_STATUS_INVALID")
    @GetMapping
    Page list(@RequestParam(required = false) String type, @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate decidedOn, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(type, status, decidedOn, q, page, size);
    }

    @Operation(operationId = "getApproval", summary = "One request")
    @ApiResponse(responseCode = "200", description = "The request; ETag = version")
    @ApiResponse(responseCode = "404", description = "APPROVAL_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        return reply(service.get(id));
    }

    @Operation(operationId = "requestDiscountApproval", summary = "Ask a manager to allow a counter bill's discount above your limit",
            description = "Needs approval.discount.request. billKey is the bill's own client id (the Idempotency-Key it will post with); the bill is let through once, at up to the approved percent, when it posts with that key. One request per bill; asking again returns it.")
    @ApiResponse(responseCode = "200", description = "The request (PENDING until a manager decides)")
    @ApiResponse(responseCode = "400", description = "APPROVAL_DISCOUNT_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "APPROVAL_DISCOUNT_EXISTS")
    @PostMapping(path = "/discount", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> requestDiscount(@RequestBody ApprovalService.DiscountRequest body) {
        return reply(service.requestDiscount(body));
    }

    @Operation(operationId = "approveApproval", summary = "Approve a request", description = "Needs approval.request.decide. Not your own request unless the rule allows it. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Approved")
    @ApiResponse(responseCode = "403", description = "APPROVAL_SELF_DECISION, COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "APPROVAL_NOT_PENDING, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/{id}/approve", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> approve(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody NoteRequest body) {
        return reply(service.approve(id, body.note(), ifMatch));
    }

    @Operation(operationId = "rejectApproval", summary = "Reject a request with a reason", description = "Needs approval.request.decide. The reason is 3 to 200 characters. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Rejected")
    @ApiResponse(responseCode = "400", description = "APPROVAL_NOTE_REQUIRED, APPROVAL_NOTE_INVALID")
    @ApiResponse(responseCode = "403", description = "APPROVAL_SELF_DECISION")
    @ApiResponse(responseCode = "409", description = "APPROVAL_NOT_PENDING, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> reject(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody NoteRequest body) {
        return reply(service.reject(id, body.note(), ifMatch));
    }

    @Operation(operationId = "cancelApproval", summary = "Withdraw a request nobody has decided", description = "The person who asked, or an approver. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "409", description = "APPROVAL_NOT_PENDING, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> cancel(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody NoteRequest body) {
        return reply(service.cancel(id, body.note(), ifMatch));
    }

    @Operation(operationId = "setApprovalRule", summary = "Switch an approval on or off and set the value above which it is needed",
            description = "Needs approval.rule.manage. threshold is a decimal string (up to 2 decimals); a document strictly above it needs approval. If-Match = the rule's version (0 when none exists yet, as options says).")
    @ApiResponse(responseCode = "200", description = "The rule")
    @ApiResponse(responseCode = "400", description = "APPROVAL_THRESHOLD_INVALID")
    @ApiResponse(responseCode = "404", description = "APPROVAL_TYPE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/rules/{type}", consumes = MediaType.APPLICATION_JSON_VALUE)
    RuleView setRule(@PathVariable String type, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody RuleRequest body) {
        return service.setRule(type, body, ifMatch);
    }

    private static ResponseEntity<Detail> reply(Detail d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
