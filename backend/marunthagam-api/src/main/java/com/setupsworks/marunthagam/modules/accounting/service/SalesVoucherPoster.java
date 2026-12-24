package com.setupsworks.marunthagam.modules.accounting.service;

import com.setupsworks.marunthagam.modules.sales.api.TenderAccounts;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.api.CashPosition;
import com.setupsworks.marunthagam.modules.accounting.api.SaleOwed;
import com.setupsworks.marunthagam.modules.accounting.repository.CashEntryStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.api.SalesBookSource;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * ACC-04: every posted sale is one voucher. Dr how it was paid (the customer's own ledger for credit), Cr Sales and the
 * output tax ledgers, the difference to Round Off. In the sale's own transaction, and once per invoice.
 */
@Service
class SalesVoucherPoster implements CashPosition, SaleOwed, TenderAccounts {

    private static final String SOURCE = "SALES_INVOICE";
    private static final String TYPE = "SALES";
    private static final String EVENT = "SALE";

    private final SalesBookSource sales;
    private final VoucherStore vouchers;
    private final CashEntryStore books;
    private final AuditRecorder audit;
    private final Clock clock;
    private final PostingRuleService rules;

    SalesVoucherPoster(SalesBookSource sales, VoucherStore vouchers, CashEntryStore books, AuditRecorder audit,
            Clock clock, PostingRuleService rules) {
        this.rules = rules;
        this.sales = sales;
        this.vouchers = vouchers;
        this.books = books;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    @Transactional
    public void on(SalePosted event) {
        post(event.tenantId(), event.invoiceId());
    }

    /** Its own transaction: the reader may be read-only, and this may post. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Balances balances(UUID tenantId, LocalDate asOn) {
        // Sales saved before posting existed; a tenant with none left costs one query.
        for (UUID id : books.unposted(tenantId, sales.postedIds(tenantId), SOURCE)) {
            post(tenantId, id);
        }
        return new Balances(books.balance(tenantId, "CASH_IN_HAND", asOn),
                books.balance(tenantId, "BANK_ACCOUNTS", asOn));
    }

    /** Its own transaction for the same reason as {@link #balances}. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Map<UUID, BigDecimal> owed(UUID tenantId, java.util.Collection<UUID> invoiceIds) {
        if (invoiceIds.isEmpty()) {
            return Map.of();
        }
        for (UUID id : books.unposted(tenantId, List.copyOf(invoiceIds), SOURCE)) {
            post(tenantId, id);
        }
        return vouchers.partyDebits(tenantId, SOURCE, TYPE, invoiceIds);
    }

    private void post(UUID tenantId, UUID invoiceId) {
        var sale = sales.find(tenantId, invoiceId).orElse(null);
        if (sale == null || sale.grandTotal().signum() <= 0 || vouchers.exists(tenantId, SOURCE, invoiceId, TYPE)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        // Signed amounts per ledger, debit positive.
        Map<UUID, BigDecimal> lines = new LinkedHashMap<>();
        if (sale.payments().isEmpty()) {
            add(lines, money(tenantId, sale, sale.paymentMode(), userId), sale.grandTotal());
        } else {
            for (var paid : sale.payments()) {
                add(lines, "VOUCHER".equals(paid.tender())
                        ? vouchers.systemLedger(tenantId, rules.code(tenantId, "GIFT_VOUCHER", "OUTSTANDING", sale.docDate()), userId, now)
                        : money(tenantId, sale, paid.tender(), userId), paid.amount());
            }
        }
        credit(lines, tenantId, rules.code(tenantId, EVENT, "SALES", sale.docDate()), sale.taxable(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "INVOICE_CHARGES", sale.docDate()), sale.charges(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "OUTPUT_CGST", sale.docDate()), sale.cgst(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "OUTPUT_SGST", sale.docDate()), sale.sgst(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "OUTPUT_IGST", sale.docDate()), sale.igst(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "OUTPUT_CESS", sale.docDate()), sale.cess(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "TCS_PAYABLE", sale.docDate()), sale.tcs(), userId);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "TDS_PAYABLE", sale.docDate()), sale.tds(), userId);
        BigDecimal rest = lines.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        credit(lines, tenantId, rules.code(tenantId, EVENT, "ROUND_OFF", sale.docDate()), rest, userId);
        List<VoucherStore.Entry> entries = new ArrayList<>();
        lines.forEach((ledger, amount) -> {
            if (amount.signum() != 0) {
                entries.add(new VoucherStore.Entry(ledger, amount.signum() > 0 ? "DR" : "CR", amount.abs()));
            }
        });
        vouchers.insert(tenantId, sale.branchId(), TYPE, sale.docDate(), SOURCE, invoiceId, "Sale " + sale.docNo(),
                entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, invoiceId,
                "Posted sale " + sale.docNo() + " to the books"));
    }

    /** Where a payment went: the cash or bank ledger of the mode, or the customer's ledger when it is owed. */
    private UUID money(UUID tenantId, SalesBookSource.Sale sale, String mode, UUID userId) {
        String system = moneyLedger(tenantId, sale.partyId(), mode, sale.docDate());
        if (system != null) {
            return vouchers.systemLedger(tenantId, system, userId, clock.instant());
        }
        if (sale.partyId() == null) {
            return vouchers.systemLedger(tenantId, rules.code(tenantId, EVENT, "CASH", sale.docDate()), userId, clock.instant());
        }
        String id = sale.partyId().toString().replace("-", "");
        String name = sale.partyName() == null ? "Customer " + id.substring(20) : sale.partyName();
        return vouchers.partyLedger(tenantId, sale.partyId(), "CUS-" + id.substring(20),
                name.length() > 120 ? name.substring(0, 120) : name, "ASSET", userId, clock.instant());
    }

    @Override
    public boolean onAccount(UUID tenantId, UUID partyId, String paymentMode) {
        return partyId != null && moneyLedger(tenantId, partyId, paymentMode, LocalDate.now(clock)) == null;
    }

    /** The system ledger a payment mode lands in; null when it is owed by the customer. */
    private String moneyLedger(UUID tenantId, UUID partyId, String mode, LocalDate on) {
        String code = mode == null ? "" : mode.trim().toUpperCase(java.util.Locale.ROOT);
        if ("CREDIT".equals(code)) {
            return null;
        }
        String configured = vouchers.modeLedger(tenantId, code);
        if (configured != null) {
            return configured;
        }
        return switch (code) {
            case "CASH" -> rules.code(tenantId, EVENT, "CASH", on);
            case "UPI", "CARD", "WALLET" -> rules.code(tenantId, EVENT, "CLEARING", on);
            default -> partyId == null ? rules.code(tenantId, EVENT, "CASH", on) : null;
        };
    }

    private void credit(Map<UUID, BigDecimal> lines, UUID tenantId, String system, BigDecimal amount, UUID userId) {
        if (amount != null && amount.signum() != 0) {
            add(lines, vouchers.systemLedger(tenantId, system, userId, clock.instant()), amount.negate());
        }
    }

    private static void add(Map<UUID, BigDecimal> lines, UUID ledger, BigDecimal amount) {
        lines.merge(ledger, amount, BigDecimal::add);
    }
}
