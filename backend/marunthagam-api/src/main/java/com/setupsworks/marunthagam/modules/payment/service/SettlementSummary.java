package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Predicate;

import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;
import com.setupsworks.marunthagam.modules.payment.repository.SettlementTotals.Group;

/** The tabs and totals over a list of payments or receipts. Reversed ones count in their tab only. */
record SettlementSummary(long recorded, long cleared, long reversed, BigDecimal paid, BigDecimal onAccount,
        long pendingCount, BigDecimal pendingAmount) {

    static SettlementSummary of(List<Group> groups, BigDecimal allocated) {
        Predicate<Group> pending = g -> g.status() == SettlementStatus.RECORDED && g.postDated();
        BigDecimal paid = amount(groups, g -> g.status() != SettlementStatus.REVERSED);
        return new SettlementSummary(count(groups, g -> g.status() == SettlementStatus.RECORDED),
                count(groups, g -> g.status() == SettlementStatus.CLEARED),
                count(groups, g -> g.status() == SettlementStatus.REVERSED), paid, paid.subtract(allocated),
                count(groups, pending), amount(groups, pending));
    }

    long all() {
        return recorded + cleared + reversed;
    }

    private static long count(List<Group> groups, Predicate<Group> which) {
        return groups.stream().filter(which).mapToLong(Group::count).sum();
    }

    private static BigDecimal amount(List<Group> groups, Predicate<Group> which) {
        return groups.stream().filter(which).map(Group::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
