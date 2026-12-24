package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * How much of a person's own tax estimate falls due by each advance-tax date (R-37). Dates, percentages and the smallest tax that
 * needs advance tax come from the reference tables. No interest is worked out and no tax is computed.
 */
public final class AdvanceTaxSchedule {

    private static final BigDecimal HUNDRED = new BigDecimal(100);

    public enum Status { PAID, PAID_LATE, OVERDUE, DUE }

    public record Instalment(int seq, int dueMonth, int dueDay, BigDecimal cumulativePercent) {
    }

    public record Rule(LocalDate effectiveFrom, int yearStartMonth, BigDecimal minimumTax, String law) {
    }

    public record Payment(LocalDate paidOn, BigDecimal amount) {
    }

    /** @param target to have paid in all by the date; {@code toPay} what is missing from it now */
    public record Line(LocalDate dueOn, BigDecimal percent, BigDecimal target, BigDecimal toPay, Status status) {
    }

    private AdvanceTaxSchedule() {
    }

    /** The first day of the tax year that {@code day} falls in. */
    public static LocalDate yearStart(LocalDate day, int startMonth) {
        LocalDate start = LocalDate.of(day.getYear(), startMonth, 1);
        return day.isBefore(start) ? start.minusYears(1) : start;
    }

    public static LocalDate dueOn(LocalDate yearStart, Instalment i) {
        LocalDate due = LocalDate.of(yearStart.getYear(), i.dueMonth(), i.dueDay());
        return due.isBefore(yearStart) ? due.plusYears(1) : due;
    }

    /** The estimate less tax already deducted by others, never below zero. */
    public static BigDecimal payable(BigDecimal estimatedTax, BigDecimal taxDeducted) {
        return estimatedTax.subtract(taxDeducted).max(BigDecimal.ZERO);
    }

    public static boolean needed(BigDecimal payable, Rule rule) {
        return payable.signum() > 0 && payable.compareTo(rule.minimumTax()) >= 0;
    }

    public static List<Line> lines(LocalDate yearStart, List<Instalment> instalments, BigDecimal payable, List<Payment> payments, LocalDate today) {
        BigDecimal paid = payments.stream().map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return instalments.stream().map(i -> {
            LocalDate due = dueOn(yearStart, i);
            BigDecimal target = payable.multiply(i.cumulativePercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal inTime = payments.stream().filter(p -> !p.paidOn().isAfter(due)).map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal toPay = target.subtract(paid).max(BigDecimal.ZERO);
            Status status = inTime.compareTo(target) >= 0 ? Status.PAID : toPay.signum() == 0 ? Status.PAID_LATE : due.isBefore(today) ? Status.OVERDUE : Status.DUE;
            return new Line(due, i.cumulativePercent(), target, toPay, status);
        }).toList();
    }
}
