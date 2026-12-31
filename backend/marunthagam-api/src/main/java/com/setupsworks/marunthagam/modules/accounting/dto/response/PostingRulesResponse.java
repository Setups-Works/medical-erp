package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PostingRules")
public record PostingRulesResponse(LocalDate today, List<Event> events, List<Ledger> ledgers) {

    /** A system ledger a rule may name. */
    @Schema(name = "PostingRuleLedger")
    public record Ledger(String code, String name, String kind) {
    }

    @Schema(name = "PostingRuleEvent")
    public record Event(String event, String label, String note, List<Role> roles) {
    }

    @Schema(name = "PostingRuleRole")
    public record Role(String role, String label, List<String> allowedKinds, Step current, List<Step> upcoming,
            List<Step> history) {
    }

    /** {@code own}: the business's own rule (it has an id), not the platform's default. */
    @Schema(name = "PostingRuleStep")
    public record Step(UUID id, String ledgerCode, String ledgerName, LocalDate effectiveFrom, boolean own) {
    }
}
