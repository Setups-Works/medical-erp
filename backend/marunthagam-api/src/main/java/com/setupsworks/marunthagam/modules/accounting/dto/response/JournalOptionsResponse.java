package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the voucher form offers; {@code money} marks cash and bank ledgers. */
@Schema(name = "JournalOptions")
public record JournalOptionsResponse(List<String> kinds, List<Branch> branches, List<Ledger> ledgers,
        List<NarrationTemplateResponse> templates, int linesMax, int narrationMax, int referenceMax) {

    @Schema(name = "JournalBranch")
    public record Branch(UUID id, String name) {
    }

    @Schema(name = "JournalLedger")
    public record Ledger(UUID id, String code, String name, String kind, boolean money) {
    }
}
