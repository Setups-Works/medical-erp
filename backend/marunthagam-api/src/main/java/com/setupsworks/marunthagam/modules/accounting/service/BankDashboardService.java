package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.accounting.domain.BankEntryClearance;
import com.setupsworks.marunthagam.modules.accounting.dto.request.BankEntryClearRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankDashboardResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankEntryPageResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankEntryResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.BankDashboardMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.BankEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.BankEntryRepository.Account;
import com.setupsworks.marunthagam.modules.accounting.repository.BankEntryRepository.Row;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.api.ChequeStatusTotals;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * The bank dashboard (ACX-08, on /finance/bank-book): each bank ledger's balance in the books and as cleared by the bank, the entries the bank has not passed yet, and where
 * the cheques stand. Entries can be marked as cleared on a day, or the mark taken back; both are audited and neither changes a voucher or a balance. The day is not in the
 * future and not before the entry's own date. Only entries dated up to today count.
 */
@Service
public class BankDashboardService {

    static final int MARK_MAX = 200;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final BankEntryRepository entries;
    private final LedgerAccountRepository ledgers;
    private final ChequeStatusTotals cheques;
    private final BankDashboardMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    BankDashboardService(BankEntryRepository entries, LedgerAccountRepository ledgers, ChequeStatusTotals cheques,
            BankDashboardMapper mapper, AuditRecorder audit, Clock clock) {
        this.entries = entries;
        this.ledgers = ledgers;
        this.cheques = cheques;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BankDashboardResponse dashboard() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        List<MoneyLedger> banks = ledgers.findUnder(tenantId, Set.of(SystemGroups.BANK));
        Map<UUID, Account> sums = entries.sumByLedger(tenantId, ids(banks), today).stream()
                .collect(Collectors.toMap(Account::getLedgerId, Function.identity()));
        BigDecimal book = BigDecimal.ZERO;
        BigDecimal cleared = BigDecimal.ZERO;
        long waiting = 0;
        List<BankDashboardResponse.Account> accounts = new ArrayList<>();
        for (MoneyLedger bank : banks) {
            Account a = sums.get(bank.getId());
            BigDecimal inBooks = bank.getOpening().add(a == null ? BigDecimal.ZERO : a.getSigned());
            BigDecimal passed = bank.getOpening().add(a == null ? BigDecimal.ZERO : Decimals.orZero(a.getClearedSigned()));
            book = book.add(inBooks);
            cleared = cleared.add(passed);
            waiting += a == null ? 0 : a.getWaiting();
            accounts.add(mapper.toAccount(bank, inBooks, passed, a == null ? 0 : a.getWaiting(),
                    a == null ? BigDecimal.ZERO : Decimals.orZero(a.getWaitingIn()),
                    a == null ? BigDecimal.ZERO : Decimals.orZero(a.getWaitingOut()),
                    a == null ? null : a.getOldestWaiting()));
        }
        return new BankDashboardResponse(today, accounts, AmountText.balance(book), AmountText.balance(cleared), waiting,
                mapper.toCheques(cheques.totals(tenantId, today)), MARK_MAX);
    }

    @Transactional(readOnly = true)
    public BankEntryPageResponse entries(UUID ledgerId, boolean cleared, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> banks = ids(ledgers.findUnder(tenantId, Set.of(SystemGroups.BANK)));
        if (ledgerId != null) {
            banks = banks.contains(ledgerId) ? List.of(ledgerId) : List.of();
        }
        Pageable at = Paging.at(page, size);
        Page<Row> found = cleared ? entries.findCleared(tenantId, banks, today(), at)
                : entries.findWaiting(tenantId, banks, today(), at);
        return new BankEntryPageResponse(found.map(mapper::toEntry).getContent(), page, size, found.getTotalElements(),
                found.getTotalPages());
    }

    @Transactional
    public List<BankEntryResponse> clear(BankEntryClearRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate on = r.clearedOn();
        if (on == null) {
            throw AccountingErrors.invalid("ACCOUNTING_CLEARED_ON_REQUIRED", "Enter the day the bank cleared it.",
                    "clearedOn");
        }
        if (on.isAfter(today())) {
            throw AccountingErrors.invalid("ACCOUNTING_CLEARED_ON_FUTURE", "The cleared date can't be in the future.",
                    "clearedOn");
        }
        Set<UUID> ids = chosen(r.entryIds());
        List<Row> rows = lock(tenantId, ids);
        if (rows.stream().anyMatch(e -> e.getClearedOn() != null)) {
            throw AccountingErrors.conflict("ACCOUNTING_ENTRY_ALREADY_CLEARED",
                    "One of these entries is already marked as cleared. Refresh and try again.");
        }
        if (rows.stream().anyMatch(e -> e.getDate().isAfter(on))) {
            throw AccountingErrors.invalid("ACCOUNTING_CLEARED_ON_BEFORE_ENTRY",
                    "The bank can't clear an entry before its own date.", "clearedOn");
        }
        entries.saveAllAndFlush(ids.stream().map(id -> new BankEntryClearance(tenantId, id, on,
                TenantContext.userId().orElse(null), clock.instant())).toList());
        record(rows, "Marked " + rows.size() + " bank entries as cleared on " + on, Map.of("cleared", false),
                Map.of("cleared", true, "clearedOn", on.toString()));
        return responses(tenantId, ids);
    }

    @Transactional
    public List<BankEntryResponse> unclear(List<UUID> entryIds) {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> ids = chosen(entryIds);
        List<Row> rows = lock(tenantId, ids);
        if (rows.stream().anyMatch(e -> e.getClearedOn() == null)) {
            throw AccountingErrors.conflict("ACCOUNTING_ENTRY_NOT_CLEARED",
                    "One of these entries is not marked as cleared. Refresh and try again.");
        }
        entries.unmark(tenantId, ids);
        record(rows, "Took back the cleared mark of " + rows.size() + " bank entries", Map.of("cleared", true),
                Map.of("cleared", false));
        return responses(tenantId, ids);
    }

    private static Set<UUID> chosen(List<UUID> entryIds) {
        Set<UUID> ids = new LinkedHashSet<>(entryIds);
        ids.remove(null);
        if (ids.isEmpty() || ids.size() > MARK_MAX) {
            throw AccountingErrors.invalid("ACCOUNTING_BANK_ENTRIES_INVALID",
                    "Choose 1 to " + MARK_MAX + " bank entries.", "entryIds");
        }
        return ids;
    }

    /** The named entries, held until the transaction ends; every one must be on a bank ledger of this business. */
    private List<Row> lock(UUID tenantId, Set<UUID> ids) {
        entries.lockEntries(tenantId, ids);
        List<Row> rows = rows(tenantId, ids);
        if (rows.size() != ids.size()) {
            throw AccountingErrors.notFound("ACCOUNTING_BANK_ENTRY_NOT_FOUND",
                    "One of these bank entries was not found.");
        }
        return rows;
    }

    private List<Row> rows(UUID tenantId, Set<UUID> ids) {
        return entries.findRows(tenantId, ids(ledgers.findUnder(tenantId, Set.of(SystemGroups.BANK))), today(), ids);
    }

    private List<BankEntryResponse> responses(UUID tenantId, Set<UUID> ids) {
        return rows(tenantId, ids).stream().map(mapper::toEntry).toList();
    }

    /** One audit row per bank ledger touched, naming the vouchers. */
    private void record(List<Row> rows, String text, Map<String, Object> before, Map<String, Object> after) {
        rows.stream().collect(Collectors.groupingBy(Row::getLedgerId)).forEach((ledger, of) -> {
            Map<String, Object> to = new LinkedHashMap<>(after);
            to.put("voucherIds", of.stream().map(r -> r.getVoucherId().toString()).toList());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, ledger, text).before(before).after(to));
        });
    }

    private static List<UUID> ids(List<MoneyLedger> ledgers) {
        return ledgers.stream().map(MoneyLedger::getId).toList();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
