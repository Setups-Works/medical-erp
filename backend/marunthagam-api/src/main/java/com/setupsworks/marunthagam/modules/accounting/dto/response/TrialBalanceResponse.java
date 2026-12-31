package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TrialBalance")
public record TrialBalanceResponse(LocalDate asOn, List<Row> rows, String totalDebit, String totalCredit,
        boolean balanced) {

    @Schema(name = "TrialRow")
    public record Row(UUID id, String code, String name, String kind, String debit, String credit) {
    }
}
