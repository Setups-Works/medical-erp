package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Loan")
public record LoanResponse(UUID id, String lender, LocalDate loanDate, String principal, String annualRatePct,
        int months, boolean secured, String outstanding, List<Instalment> schedule) {

    @Schema(name = "LoanInstalment")
    public record Instalment(int number, LocalDate dueDate, String emi, String principal, String interest,
            String balance, boolean paid) {
    }
}
