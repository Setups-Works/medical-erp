package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerGroup;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerGroupRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.GroupMovement;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.Movement;

import org.springframework.stereotype.Component;
/** What a period did to every ledger, for the final accounts, the income-tax overview and the year closing. */
@Component
class LedgerMovements {

    /**
     * One ledger; signed figures are Dr positive.
     *
     * @param kind the ledger's own
     * @param nature its group's, else its own kind
     * @param closing opening plus every entry up to the last day
     * @param movement the entries of the period
     */
    record LedgerFacts(UUID id, String code, String name, String kind, String groupCode, String groupName,
            String nature, boolean affectsGrossProfit, BigDecimal closing, BigDecimal movement) {
    }

    private static final Comparator<LedgerFacts> CHART_ORDER = Comparator.comparing(LedgerFacts::nature)
            .thenComparing(LedgerFacts::groupName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(LedgerFacts::name, String.CASE_INSENSITIVE_ORDER);

    private static final Set<String> PROFIT = Set.of("INCOME", "EXPENSE");

    private final LedgerAccountRepository ledgers;
    private final LedgerGroupRepository groups;
    private final VoucherEntryRepository entries;

    LedgerMovements(LedgerAccountRepository ledgers, LedgerGroupRepository groups, VoucherEntryRepository entries) {
        this.ledgers = ledgers;
        this.groups = groups;
        this.entries = entries;
    }

    /** Every ledger with its group, in chart order. */
    List<LedgerFacts> facts(UUID tenantId, LocalDate from, LocalDate to) {
        Map<UUID, LedgerGroup> byId = groups.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(LedgerGroup::getId, Function.identity()));
        Map<UUID, Movement> sums = entries.sumByLedger(tenantId, from, to).stream()
                .collect(Collectors.toMap(Movement::getLedgerId, Function.identity()));
        return ledgers.findByTenantId(tenantId).stream()
                .map(l -> facts(l, l.getGroupId() == null ? null : byId.get(l.getGroupId()), sums.get(l.getId())))
                .sorted(CHART_ORDER).toList();
    }

    /** Sales before tax less returns, and all income less all expenses before the change in stock. */
    record Result(BigDecimal turnover, BigDecimal income) {
    }

    Result result(UUID tenantId, LocalDate from, LocalDate to) {
        List<LedgerGroup> all = groups.findByTenantId(tenantId);
        Map<UUID, LedgerGroup> byId = all.stream().collect(Collectors.toMap(LedgerGroup::getId, Function.identity()));
        Set<UUID> sales = under(all, SystemGroups.SALES);
        BigDecimal turnover = BigDecimal.ZERO;
        BigDecimal income = BigDecimal.ZERO;
        for (GroupMovement m : entries.sumByGroup(tenantId, from, to)) {
            LedgerGroup group = m.getGroupId() == null ? null : byId.get(m.getGroupId());
            if (group != null && sales.contains(group.getId())) {
                turnover = turnover.subtract(m.getSigned());
            }
            if (PROFIT.contains(group == null ? m.getKind() : group.getNature())) {
                income = income.subtract(m.getSigned());
            }
        }
        return new Result(turnover, income);
    }

    /** A system group and every group below it. */
    private static Set<UUID> under(List<LedgerGroup> all, String systemCode) {
        Set<UUID> found = all.stream().filter(g -> systemCode.equals(g.getSystemCode())).map(LedgerGroup::getId)
                .collect(Collectors.toCollection(HashSet::new));
        boolean more = !found.isEmpty();
        while (more) {
            more = found.addAll(all.stream().filter(g -> g.getParentId() != null && found.contains(g.getParentId()))
                    .map(LedgerGroup::getId).toList());
        }
        return found;
    }

    private static LedgerFacts facts(LedgerAccount l, LedgerGroup g, Movement sum) {
        BigDecimal opening = "CR".equals(l.getOpeningSide()) ? l.getOpeningBalance().negate() : l.getOpeningBalance();
        return new LedgerFacts(l.getId(), l.getCode(), l.getName(), l.getKind(), g == null ? null : g.getSystemCode(),
                g == null ? null : g.getName(), g == null ? l.getKind() : g.getNature(),
                g != null && g.isAffectsGrossProfit(), sum == null ? opening : opening.add(sum.getTotal()),
                sum == null ? BigDecimal.ZERO : Decimals.orZero(sum.getMovement()));
    }
}
