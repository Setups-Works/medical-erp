package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.dto.request.PostingRuleRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PostingRulesResponse;
import com.setupsworks.marunthagam.modules.accounting.service.PostingRuleService;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Posting rules (ACX-17): which ledger each part of a document posts to, effective-dated. */
@RestController
@RequestMapping(path = "/api/v1/accounting/posting-rules", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Posting rules", description = "Which system ledger each part of a sale, purchase, return and interest note posts to, from a date.")
@RequiresPermission(PostingRuleController.VIEW)
class PostingRuleController {

    static final String VIEW = "accounting.posting.view";

    private final PostingRuleService service;
    private final PermissionChecker permissions;

    PostingRuleController(PostingRuleService service, PermissionChecker permissions) {
        this.service = service;
        this.permissions = permissions;
    }

    @Operation(operationId = "listPostingRules", summary = "Every document event with the ledger each part posts to today, the coming rules and the history",
            description = "Needs accounting.posting.view. `ledgers` is the list of system ledgers a rule may name; each role says which kinds it allows.")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping
    PostingRulesResponse list() {
        return service.list();
    }

    @Operation(operationId = "addPostingRule", summary = "From a date on, post this part of the document to another ledger",
            description = "Needs accounting.posting.manage. The date is today or later (at most a year ahead); posted vouchers never change. One rule per part and start day.")
    @ApiResponse(responseCode = "200", description = "Saved; the new list")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_POSTING_ROLE_INVALID, ACCOUNTING_POSTING_LEDGER_INVALID, ACCOUNTING_POSTING_LEDGER_KIND, ACCOUNTING_POSTING_DATE_PAST, ACCOUNTING_POSTING_DATE_FAR")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_POSTING_DATE_TAKEN")
    @RequiresPermission("accounting.posting.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    PostingRulesResponse add(@RequestBody PostingRuleRequest r) {
        permissions.require(VIEW); // the answer is the whole list, so both are needed
        return service.add(r);
    }

    @Operation(operationId = "removePostingRule", summary = "Remove a coming rule of your own",
            description = "Needs accounting.posting.manage. Only a rule that has not started; a started one is history.")
    @ApiResponse(responseCode = "200", description = "Removed; the new list")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_POSTING_RULE_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_POSTING_RULE_STARTED")
    @RequiresPermission("accounting.posting.manage")
    @DeleteMapping("/{id}")
    PostingRulesResponse remove(@PathVariable UUID id) {
        permissions.require(VIEW);
        return service.remove(id);
    }
}
