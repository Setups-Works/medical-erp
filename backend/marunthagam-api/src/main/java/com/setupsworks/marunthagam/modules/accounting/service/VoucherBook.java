package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;
import com.setupsworks.marunthagam.modules.accounting.repository.SystemLedgerRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository.SourceDebit;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.PeriodLocks;

import org.springframework.stereotype.Component;

/**
 * Where every document's voucher is posted, and the ledgers it posts to. It runs in the document's own transaction; the
 * caller records the audit entry, because only it knows what the voucher is for.
 */
@Component
class VoucherBook {

    /** One debit (DR) or credit (CR) of a voucher. */
    record Entry(UUID ledgerId, String side, BigDecimal amount) {

        Entry opposite() {
            return new Entry(ledgerId, "DR".equals(side) ? "CR" : "DR", amount);
        }
    }

    private static final int CODE_MAX = 20;

    private final VoucherRepository vouchers;
    private final VoucherEntryRepository entries;
    private final LedgerAccountRepository ledgers;
    private final SystemLedgerRepository systemLedgers;
    private final PaymentModeLookup modes;
    private final PeriodLocks locks;

    VoucherBook(VoucherRepository vouchers, VoucherEntryRepository entries, LedgerAccountRepository ledgers,
            SystemLedgerRepository systemLedgers, PaymentModeLookup modes, PeriodLocks locks) {
        this.vouchers = vouchers;
        this.entries = entries;
        this.ledgers = ledgers;
        this.systemLedgers = systemLedgers;
        this.modes = modes;
        this.locks = locks;
    }

    /** Those of a source type's documents that have no voucher at all yet, in the same order. */
    List<UUID> unposted(UUID tenantId, List<UUID> ids, String sourceType) {
        Set<UUID> posted = Set.copyOf(vouchers.findSourceIds(tenantId, sourceType));
        return ids.stream().filter(id -> !posted.contains(id)).toList();
    }

    /** Opening balances plus vouchers up to the day of every ledger under a system group, Dr positive. */
    BigDecimal balance(UUID tenantId, String group, LocalDate asOn) {
        List<MoneyLedger> under = ledgers.findUnder(tenantId, Set.of(group));
        return Decimals.sum(under.stream().map(MoneyLedger::getOpening).toList()).add(Decimals.orZero(
                entries.sumBefore(tenantId, under.stream().map(MoneyLedger::getId).toList(), asOn.plusDays(1))));
    }

    boolean exists(UUID tenantId, String sourceType, UUID sourceId, String voucherType) {
        return vouchers.existsByTenantIdAndSourceTypeAndSourceIdAndVoucherType(tenantId, sourceType, sourceId,
                voucherType);
    }

    Optional<Voucher> find(UUID tenantId, String sourceType, UUID sourceId, String voucherType) {
        return vouchers.findByTenantIdAndSourceTypeAndSourceIdAndVoucherType(tenantId, sourceType, sourceId,
                voucherType);
    }

    /** The lines that undo a document's voucher; empty when it was posted before the books existed. */
    Optional<List<Entry>> mirror(UUID tenantId, String sourceType, UUID sourceId, String voucherType) {
        return find(tenantId, sourceType, sourceId, voucherType).map(v -> v.getEntries().stream()
                .map(e -> new Entry(e.getLedgerId(), e.getSide(), e.getAmount()).opposite()).toList());
    }

    /**
     * Posts a voucher. A locked period (PLT-23) takes nothing: neither a voucher dated in it nor the reversal of one.
     */
    UUID insert(UUID tenantId, UUID branchId, String voucherType, LocalDate date, String sourceType, UUID sourceId,
            String narration, List<Entry> entries, UUID userId, Instant now) {
        locks.requireOpen(tenantId, branchId, date);
        if (voucherType.endsWith(Voucher.REVERSAL)) {
            String reversed = voucherType.substring(0, voucherType.length() - Voucher.REVERSAL.length());
            find(tenantId, sourceType, sourceId, reversed)
                    .ifPresent(original -> locks.requireOpen(tenantId, branchId, original.getDate()));
        }
        Voucher voucher = new Voucher(tenantId, branchId, voucherType, date, sourceType, sourceId, narration, userId,
                now);
        entries.forEach(e -> voucher.add(e.ledgerId(), e.side(), e.amount()));
        return vouchers.saveAndFlush(voucher).getId();
    }

    /** The business's ledger for a system code, made from the reference list the first time; null for an unknown code. */
    UUID systemLedger(UUID tenantId, String systemCode, UUID userId, Instant now) {
        return ledgers.findIdBySystemCode(tenantId, systemCode)
                .or(() -> systemLedgers.findByCode(systemCode).map(s -> addOnce(tenantId,
                        () -> ledgers.findIdBySystemCode(tenantId, systemCode),
                        () -> LedgerAccount.ofSystem(s, tenantId, freeCode(tenantId, s.getCode()), null, userId, now))))
                .orElse(null);
    }

    /** The code of a system ledger, or one with a suffix when the business gave that code to a ledger of its own. */
    String freeCode(UUID tenantId, String systemCode) {
        if (!ledgers.codeTaken(tenantId, systemCode)) {
            return systemCode;
        }
        return systemCode.substring(0, Math.min(systemCode.length(), CODE_MAX - 3)) + ".S";
    }

    /** The system code of the cash or bank ledger a payment mode settles to; null for an unknown mode. */
    String modeLedger(UUID tenantId, String modeCode) {
        return modes.ledgerCode(tenantId, modeCode).orElse(null);
    }

    /** The supplier's own ledger (a liability), made the first time they are posted. */
    UUID supplierLedger(UUID tenantId, UUID supplierId, String code, String name, UUID userId, Instant now) {
        return partyLedger(tenantId, supplierId, code, name, "LIABILITY", userId, now);
    }

    /** A customer's own ledger (an asset: what they owe us), made the first time they are posted. */
    UUID customerLedger(UUID tenantId, UUID customerId, String code, String name, UUID userId, Instant now) {
        return partyLedger(tenantId, customerId, code, name, "ASSET", userId, now);
    }

    /** The ledger of a customer a bill names, under the code every bill, receipt and note of theirs uses. */
    UUID customerLedger(UUID tenantId, UUID customerId, String customerName, UUID userId, Instant now) {
        String id = customerId.toString().replace("-", "").substring(20);
        String name = customerName == null ? "Customer " + id : customerName;
        return customerLedger(tenantId, customerId, "CUS-" + id, name.length() > 120 ? name.substring(0, 120) : name,
                userId, now);
    }

    private UUID partyLedger(UUID tenantId, UUID partyId, String code, String name, String kind, UUID userId,
            Instant now) {
        return ledgers.findIdByParty(tenantId, partyId).orElseGet(() -> addOnce(tenantId,
                () -> ledgers.findIdByParty(tenantId, partyId),
                () -> LedgerAccount.ofParty(tenantId, partyId, code, name, kind, null, userId, now)));
    }

    /** Two documents posted at once may both need a new ledger: the second one waits and finds the first one's. */
    private UUID addOnce(UUID tenantId, Supplier<Optional<UUID>> find, Supplier<LedgerAccount> make) {
        ledgers.lockChart(tenantId);
        return find.get().orElseGet(() -> ledgers.saveAndFlush(make.get()).getId());
    }

    /** Per source document that has a voucher of the type, the debit it put on a party's own ledger (0 when none). */
    Map<UUID, BigDecimal> partyDebits(UUID tenantId, String sourceType, String voucherType, Collection<UUID> sourceIds) {
        return vouchers.sumPartyDebits(tenantId, sourceType, voucherType, sourceIds).stream()
                .collect(Collectors.toMap(SourceDebit::getSourceId, d -> Decimals.orZero(d.getAmount())));
    }
}
