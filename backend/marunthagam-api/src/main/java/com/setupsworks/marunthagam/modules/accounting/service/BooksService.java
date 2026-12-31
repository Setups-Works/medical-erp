package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerGroup;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.dto.request.LedgerRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerBookResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TrialBalanceResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.VoucherResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.BooksMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.Balanced;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerGroupRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.Posted;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * Reading the books (ACC-03, ACC-06, ACC-08): the chart of accounts with balances, one ledger's entries with a running
 * balance, and the trial balance. A balance is shown as an amount and a side, Dr or Cr, never as a negative number.
 * Adding a ledger of your own is the only write; vouchers come from documents ({@link VoucherBook}). Builder's
 * choices, a CA to confirm: opening balances count from the first day, party openings are not in the trial balance
 * until the party ledgers carry them, and a ledger's kind is one of the lookup's five natures.
 */
@Service
public class BooksService {

    private static final String KINDS = "ledger_kind";
    private static final int NAME_MAX = 120;
    private static final Limit LEDGERS = Limit.of(1000);
    private static final Limit ENTRIES = Limit.of(2000);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/-]{0,19}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final LedgerAccountRepository ledgers;
    private final LedgerGroupRepository groups;
    private final VoucherRepository vouchers;
    private final VoucherEntryRepository entries;
    private final BooksMapper mapper;
    private final LookupLists lists;
    private final AuditRecorder audit;
    private final Clock clock;

    BooksService(LedgerAccountRepository ledgers, LedgerGroupRepository groups, VoucherRepository vouchers,
            VoucherEntryRepository entries, BooksMapper mapper, LookupLists lists, AuditRecorder audit, Clock clock) {
        this.ledgers = ledgers;
        this.groups = groups;
        this.vouchers = vouchers;
        this.entries = entries;
        this.mapper = mapper;
        this.lists = lists;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LedgerListResponse ledgers(String kind, String q, LocalDate asOn) {
        LocalDate on = asOn == null ? today() : asOn;
        List<String> kinds = lists.options(KINDS).stream().map(LookupItem::code).toList();
        String only = kind == null || kind.isBlank() ? "" : kind;
        if (!only.isEmpty() && !kinds.contains(only)) {
            throw AccountingErrors.invalid("ACCOUNTING_KIND_INVALID", "Choose one of the listed kinds.");
        }
        String pattern = q == null || q.isBlank() ? "%" : SearchText.contains(q.trim());
        return new LedgerListResponse(on, kinds, ledgers
                .findBalances(TenantContext.requireTenantId(), on, only, pattern, LEDGERS).stream()
                .map(l -> mapper.toLedger(l, signed(l))).toList());
    }

    @Transactional
    public LedgerResponse addLedger(LedgerRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = SearchText.tidy(r.name());
        if (name.isEmpty() || name.length() > NAME_MAX || CONTROL.matcher(name).find()) {
            throw AccountingErrors.invalid("ACCOUNTING_LEDGER_NAME_INVALID",
                    "Enter the ledger's name (up to 120 characters).", "name");
        }
        if (!lists.contains(KINDS, r.kind())) {
            throw AccountingErrors.invalid("ACCOUNTING_KIND_INVALID", "Choose what kind of ledger this is.", "kind");
        }
        if (r.groupId() != null) {
            LedgerGroup group = groups.findByTenantIdAndId(tenantId, r.groupId()).orElseThrow(() ->
                    AccountingErrors.notFound("ACCOUNTING_GROUP_NOT_FOUND", "That group does not exist."));
            if (!group.getNature().equals(r.kind())) {
                throw AccountingErrors.invalid("ACCOUNTING_KIND_INVALID", "A ledger is the same kind as its group.",
                        "kind");
            }
        }
        ledgers.lockChart(tenantId);
        if (ledgers.nameTaken(tenantId, name, null)) {
            throw AccountingErrors.conflict("ACCOUNTING_LEDGER_NAME_TAKEN", "There is already a ledger with this name.")
                    .setProperty("field", "name");
        }
        LedgerAccount ledger = ledgers.saveAndFlush(LedgerAccount.own(tenantId, code(tenantId, r.code()), name, r.kind(),
                r.groupId(), TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, ledger.getId(), "Added ledger " + name)
                .after(Map.of("code", ledger.getCode(), "kind", r.kind())));
        return mapper.toNewLedger(ledger);
    }

    /** The code the caller chose, or the next free number. */
    private String code(UUID tenantId, String text) {
        String code = text == null ? "" : text.trim();
        if (code.isEmpty()) {
            long next = ledgers.countByTenantId(tenantId);
            do {
                code = "L" + String.format("%04d", ++next);
            } while (ledgers.codeTaken(tenantId, code));
            return code;
        }
        if (!CODE.matcher(code).matches()) {
            throw AccountingErrors.invalid("ACCOUNTING_LEDGER_CODE_INVALID",
                    "Use letters, digits and . _ / - only (up to 20).", "code");
        }
        if (ledgers.codeTaken(tenantId, code)) {
            throw AccountingErrors.conflict("ACCOUNTING_LEDGER_CODE_TAKEN", "There is already a ledger with this code.")
                    .setProperty("field", "code");
        }
        return code;
    }

    @Transactional(readOnly = true)
    public LedgerBookResponse book(UUID ledgerId, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        BooksPeriod period = BooksPeriod.upToTenYears(from, to, today());
        LedgerAccount ledger = ledgers.findByTenantIdAndId(tenantId, ledgerId).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_LEDGER_NOT_FOUND", "This ledger doesn't exist."));
        BigDecimal opening = signedOpening(ledger.getOpeningBalance(), ledger.getOpeningSide())
                .add(Decimals.orZero(entries.sumBefore(tenantId, Set.of(ledgerId), period.from())));
        BigDecimal running = opening;
        List<LedgerBookResponse.Entry> out = new ArrayList<>();
        for (Posted e : entries.findOfLedger(tenantId, ledgerId, period.from(), period.to(), ENTRIES)) {
            running = "DR".equals(e.getSide()) ? running.add(e.getAmount()) : running.subtract(e.getAmount());
            out.add(mapper.toEntry(e, running));
        }
        return new LedgerBookResponse(ledger.getId(), ledger.getCode(), ledger.getName(), ledger.getKind(),
                period.from(), period.to(), AmountText.balance(opening), out, AmountText.balance(running),
                out.size() >= ENTRIES.max());
    }

    @Transactional(readOnly = true)
    public VoucherResponse voucher(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        Voucher voucher = vouchers.findByTenantIdAndId(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_VOUCHER_NOT_FOUND", "This voucher doesn't exist."));
        return mapper.toVoucher(voucher, entries.findLines(tenantId, id));
    }

    @Transactional(readOnly = true)
    public TrialBalanceResponse trialBalance(LocalDate asOn) {
        LocalDate on = asOn == null ? today() : asOn;
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        List<TrialBalanceResponse.Row> rows = new ArrayList<>();
        for (Balanced l : ledgers.findBalances(TenantContext.requireTenantId(), on, "", "%", LEDGERS)) {
            BigDecimal balance = signed(l);
            if (balance.signum() == 0 && l.getDebit() == null && l.getCredit() == null) {
                continue; // a ledger nothing has touched stays off the trial balance
            }
            debit = debit.add(balance.max(BigDecimal.ZERO));
            credit = credit.add(balance.min(BigDecimal.ZERO).negate());
            rows.add(mapper.toTrialRow(l, balance));
        }
        return new TrialBalanceResponse(on, rows, AmountText.two(debit), AmountText.two(credit),
                debit.compareTo(credit) == 0);
    }

    /** Opening plus the entries, Dr positive. */
    private static BigDecimal signed(Balanced l) {
        return signedOpening(l.getOpeningBalance(), l.getOpeningSide()).add(Decimals.orZero(l.getDebit()))
                .subtract(Decimals.orZero(l.getCredit()));
    }

    private static BigDecimal signedOpening(BigDecimal amount, String side) {
        return "CR".equals(side) ? amount.negate() : amount;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
