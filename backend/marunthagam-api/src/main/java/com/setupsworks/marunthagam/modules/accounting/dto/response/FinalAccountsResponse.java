package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FinalAccounts")
public record FinalAccountsResponse(LocalDate from, LocalDate to, String openingStock, String closingStock,
        Side tradingDebit, Side tradingCredit, String grossProfit, Side plDebit, Side plCredit, String netProfit,
        Side assets, Side liabilities, boolean balanced, List<Group> groups, List<String> notes) {

    @Schema(name = "FinalAccountsLedger")
    public record Ledger(UUID id, String code, String name, String amount) {
    }

    @Schema(name = "FinalAccountsLine")
    public record Line(String label, String amount, List<Ledger> ledgers) {
    }

    @Schema(name = "FinalAccountsGroup")
    public record Group(String name, String nature, String debit, String credit, int ledgers) {
    }

    @Schema(name = "FinalAccountsSide")
    public record Side(List<Line> lines, String total) {
    }
}
