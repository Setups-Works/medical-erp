package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.PostingRuleService;
import com.setupsworks.marunthagam.modules.accounting.service.PostingRuleService.Rules;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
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

/** Posting rules (ACX-17): which ledger each part of a document posts to, effective-dated. Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/accounting/posting-rules", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Posting rules", description = "Which system ledger each part of a sale, purchase, return and interest note posts to, from a date.")
class PostingRuleController {

    @Schema(name = "PostingRuleRequest")
    record AddRequest(String event, String role, String ledgerCode, LocalDate effectiveFrom) {
    }

    private final PostingRuleService service;

    PostingRuleController(PostingRuleService service) {
        this.service = service;
    }

    @Operation(operationId = "listPostingRules", summary = "Every document event with the ledger each part posts to today, the coming rules and the history",
            description = "Needs accounting.posting.view. `ledgers` is the list of system ledgers a rule may name; each role says which kinds it allows.")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping
    Rules list() {
        return service.list();
    }

    @Operation(operationId = "addPostingRule", summary = "From a date on, post this part of the document to another ledger",
            description = "Needs accounting.posting.manage. The date is today or later (at most a year ahead); posted vouchers never change. One rule per part and start day.")
    @ApiResponse(responseCode = "200", description = "Saved; the new list")
    @ApiResponse(responseCode = "400", description = "ACCOUNTING_POSTING_ROLE_INVALID, ACCOUNTING_POSTING_LEDGER_INVALID, ACCOUNTING_POSTING_LEDGER_KIND, ACCOUNTING_POSTING_DATE_PAST, ACCOUNTING_POSTING_DATE_FAR")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_POSTING_DATE_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    Rules add(@RequestBody AddRequest r) {
        return service.add(r.event(), r.role(), r.ledgerCode(), r.effectiveFrom());
    }

    @Operation(operationId = "removePostingRule", summary = "Remove a coming rule of your own",
            description = "Needs accounting.posting.manage. Only a rule that has not started; a started one is history.")
    @ApiResponse(responseCode = "200", description = "Removed; the new list")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_POSTING_RULE_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_POSTING_RULE_STARTED")
    @DeleteMapping("/{id}")
    Rules remove(@PathVariable UUID id) {
        return service.remove(id);
    }
}
