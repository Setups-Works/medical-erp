package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The equal monthly instalments of a loan on the reducing balance; the last one takes what is left. */
public final class LoanSchedule {

    private static final BigDecimal MONTHS_PERCENT = BigDecimal.valueOf(1200);

    /** {@code balance}: still owed after it. */
    public record Instalment(int number, LocalDate dueDate, BigDecimal principal, BigDecimal interest,
            BigDecimal balance) {

        public BigDecimal total() {
            return principal.add(interest);
        }
    }

    private LoanSchedule() {
    }

    public static List<Instalment> of(Loan loan) {
        BigDecimal rate = loan.getAnnualRatePct().divide(MONTHS_PERCENT, MathContext.DECIMAL64);
        BigDecimal emi = emi(loan.getPrincipal(), rate, loan.getMonths());
        List<Instalment> rows = new ArrayList<>();
        BigDecimal balance = money(loan.getPrincipal());
        for (int n = 1; n <= loan.getMonths(); n++) {
            BigDecimal interest = money(balance.multiply(rate));
            BigDecimal principal = n == loan.getMonths() ? balance
                    : emi.subtract(interest).max(BigDecimal.ZERO).min(balance);
            balance = balance.subtract(principal);
            rows.add(new Instalment(n, loan.getLoanDate().plusMonths(n), money(principal), interest, balance));
        }
        return rows;
    }

    private static BigDecimal emi(BigDecimal principal, BigDecimal rate, int months) {
        if (rate.signum() == 0) {
            return principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        }
        BigDecimal factor = BigDecimal.ONE.add(rate).pow(months, MathContext.DECIMAL64);
        return principal.multiply(rate).multiply(factor)
                .divide(factor.subtract(BigDecimal.ONE), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
