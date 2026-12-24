package com.setupsworks.marunthagam.modules.identity.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.identity.service.AccountantAccessService;
import com.setupsworks.marunthagam.modules.identity.service.AccountantAccessService.AccessPage;
import com.setupsworks.marunthagam.modules.identity.service.AccountantAccessService.AccessView;
import com.setupsworks.marunthagam.modules.identity.service.AccountantAccessService.InviteRequest;
import com.setupsworks.marunthagam.modules.identity.service.AccountantAccessService.Options;
import com.setupsworks.marunthagam.modules.identity.service.AccountantAccessService.ViewPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Accountant (CA) access (/admin/accountant-access, PLT-27). Permissions are checked in the service; the tenant comes from the token only; another business's accountant is a 404. */
@RestController
@RequestMapping(path = "/api/v1/accountant-access", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Accountant access", description = "Invite an outside accountant to see the books, GST and reports read-only until a chosen day; every view is recorded.")
class AccountantAccessController {

    @Schema(name = "ExtendAccountantRequest")
    record ExtendRequest(LocalDate endsOn) {
    }

    private final AccountantAccessService service;

    AccountantAccessController(AccountantAccessService service) {
        this.service = service;
    }

    @Operation(operationId = "getAccountantAccessOptions", summary = "Limits and what an accountant can see", description = "Needs identity.accountant.view. The scope is the list of view and export permissions the accountant role holds.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listAccountantAccess", summary = "Outside accountants, newest first", description = "Needs identity.accountant.view. Status: INVITED, INVITE_EXPIRED, ACTIVE, ENDED (last day passed) or REVOKED.")
    @GetMapping
    AccessPage list(@RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(page, size);
    }

    @Operation(operationId = "inviteAccountant", summary = "Invite an outside accountant", description = "Needs identity.accountant.manage. The id is made by the client: repeating the call returns the same access. The invitation goes by email.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AccessView invite(@RequestBody InviteRequest request) {
        return service.invite(request);
    }

    @Operation(operationId = "extendAccountantAccess", summary = "Change the last day of access", description = "Needs identity.accountant.manage. If-Match = version.")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    AccessView extend(@PathVariable UUID id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody ExtendRequest request) {
        return service.extend(id, Versions.fromIfMatch(ifMatch), request.endsOn());
    }

    @Operation(operationId = "revokeAccountantAccess", summary = "End an accountant's access now", description = "Needs identity.accountant.manage. The next call the accountant makes is refused. If-Match = version.")
    @PostMapping("/{id}/revoke")
    AccessView revoke(@PathVariable UUID id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return service.revoke(id, Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "resendAccountantInvitation", summary = "Send the invitation again", description = "Needs identity.accountant.manage. Only while the invitation is not accepted.")
    @PostMapping("/{id}/resend")
    AccessView resend(@PathVariable UUID id) {
        return service.resend(id);
    }

    @Operation(operationId = "listAccountantViews", summary = "What the accountant looked at", description = "Needs identity.accountant.view. Every call the accountant made (method and path), newest first.")
    @GetMapping("/{id}/views")
    ViewPage views(@PathVariable UUID id, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.views(id, page, size);
    }
}
