package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IncomeTaxOverview", description = "taxYear: the year it starts in. needed: null without an estimate, else whether advance tax is payable at all.")
public record IncomeTaxOverviewResponse(LocalDate today, List<Taxpayer> taxpayers, String pan, int taxYear,
        int firstTaxYear, int currentTaxYear, LocalDate yearStart, LocalDate yearEnd, Books books, Books yearBefore,
        Estimate estimate, Boolean needed, String minimumTax, String law, List<Instalment> instalments,
        List<Payment> payments, String paid, boolean canManage) {

    @Schema(name = "IncomeTaxpayer")
    public record Taxpayer(String pan, String names) {
    }

    @Schema(name = "IncomeTaxBooks", description = "turnover: sales before GST, less returns")
    public record Books(LocalDate from, LocalDate to, String turnover, String profit) {
    }

    @Schema(name = "AdvanceTaxEstimate")
    public record Estimate(String scheme, String estimatedTax, String taxDeducted, String payable, long version) {
    }

    @Schema(name = "AdvanceTaxInstalment", description = "target: to have paid in all by dueOn; toPay: what is missing from it now. Amounts and status only when there is an estimate that needs advance tax.")
    public record Instalment(LocalDate dueOn, String percent, String target, String toPay,
            @Schema(allowableValues = { "PAID", "PAID_LATE", "OVERDUE", "DUE" }) String status) {
    }

    @Schema(name = "AdvanceTaxPayment")
    public record Payment(UUID id, LocalDate paidOn, String amount, String challanNo) {
    }
}
