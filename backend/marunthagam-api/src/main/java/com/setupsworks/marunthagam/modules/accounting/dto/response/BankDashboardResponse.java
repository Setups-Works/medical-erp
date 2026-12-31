package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BankDashboard")
public record BankDashboardResponse(LocalDate asOn, List<Account> accounts, BalanceResponse totalBookBalance,
        BalanceResponse totalClearedBalance, long unreconciledCount, Cheques cheques, int markMax) {

    /** {@code clearedBalance}: the opening balance and every cleared entry, what the bank statement should show. */
    @Schema(name = "BankDashboardAccount")
    public record Account(UUID ledgerId, String name, BalanceResponse bookBalance, BalanceResponse clearedBalance,
            long unreconciledCount, String unreconciledReceipts, String unreconciledPayments,
            LocalDate oldestUnreconciled) {
    }

    @Schema(name = "BankDashboardCheques")
    public record Cheques(long issued, String issuedAmount, long issuedCleared, long issuedCancelled, long received,
            String receivedAmount, long postDated, String postDatedAmount, long receivedCleared) {
    }
}
