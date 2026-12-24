package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Ageing;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The supplier ledger (/masters/suppliers/[id]/ledger, PTY-06): a statement of what the business owes one supplier,
 * built from POSTED purchase invoices (Cr), POSTED purchase debit notes (Dr) and payments to the supplier (Dr), oldest
 * first with a running balance, plus the supplier's opening balance when one is recorded. Drafts, reversed invoices,
 * cancelled debit notes and reversed payments are not listed and not counted. Vouchers and journal entries do not
 * exist yet, so nothing else changes the balance. Read-only; needs {@code party.ledger.view}. A customer, a doctor, an unknown id and another tenant's
 * supplier all answer the same 404. The maths is in {@link SupplierLedgerMaths}.
 * <p>
 * Reads every posted document of the supplier into memory (a supplier has at most some thousands) so that a page's
 * running balance is always right, whatever the page.
 */
@Service
public class SupplierLedgerService {

    public static final String VIEW = "party.ledger.view";

    /** Basis codes of the ageing (the invoice carries no due date column yet). */
    public static final String BASIS_CREDIT_DAYS = "INVOICE_DATE_PLUS_CREDIT_DAYS";
    public static final String BASIS_INVOICE_DATE = "INVOICE_DATE";

    private final SupplierBooks books;
    private final PermissionChecker permissions;
    private final SupplierLedgerProperties properties;

    SupplierLedgerService(SupplierBooks books, PermissionChecker permissions, SupplierLedgerProperties properties) {
        this.books = books;
        this.permissions = permissions;
        this.properties = properties;
    }

    @Schema(name = "SupplierLedgerSupplier")
    public record LedgerSupplier(UUID id, String name, String gstin) {
    }

    /** {@code side} is CR (we owe the supplier), DR (the supplier owes us) or NIL (zero); {@code amount} is never negative. */
    @Schema(name = "SupplierLedgerBalance")
    public record LedgerBalance(String amount, String side) {
    }

    @Schema(name = "SupplierLedgerEntry")
    public record LedgerEntry(LocalDate date, String docType, String docNo, UUID docId, UUID branchId, String branchName,
            String debit, String credit, String balance, String balanceSide) {
    }

    @Schema(name = "SupplierLedgerTotals")
    public record LedgerTotals(String billed, String debitNotes, String payments, String outstanding, String outstandingSide) {
    }

    @Schema(name = "SupplierLedgerBucket")
    public record LedgerBucket(String label, Integer fromDays, Integer toDays, String amount) {
    }

    @Schema(name = "SupplierLedgerAgeing")
    public record LedgerAgeing(LocalDate asOf, String basis, Integer creditDays, List<LedgerBucket> buckets,
            String total, String unappliedCredit) {
    }

    @Schema(name = "SupplierLedgerBranch")
    public record LedgerBranch(UUID id, String name) {
    }

    @Schema(name = "SupplierLedgerPage")
    public record SupplierLedger(LedgerSupplier supplier, LedgerBalance openingBalance, boolean openingRecorded,
            List<LedgerEntry> entries, LedgerTotals totals, LedgerAgeing ageing, List<LedgerBranch> branches,
            List<String> notes, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public SupplierLedger ledger(UUID supplierId, LocalDate from, LocalDate to, UUID branchId, LocalDate asOfParam,
            int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        SupplierBooks.Books loaded = books.load(tenantId, supplierId);
        SupplierRef supplier = loaded.supplier();
        SupplierTerms.Terms t = loaded.terms();
        checkRange(from, to);
        LocalDate asOf = books.asOf(asOfParam);
        List<Doc> all = loaded.docs();

        // The branch choices are the branches this supplier has documents in, before any filter is applied.
        Map<UUID, String> branchNames = new LinkedHashMap<>();
        all.forEach(d -> branchNames.putIfAbsent(d.branchId(), d.branchName()));
        List<LedgerBranch> branches = branchNames.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .map(e -> new LedgerBranch(e.getKey(), e.getValue())).toList();

        List<Doc> scope = branchId == null ? all : all.stream().filter(d -> branchId.equals(d.branchId())).toList();
        // The opening balance belongs to the supplier, not to a branch: a branch view starts from nothing.
        BigDecimal partyOpening = branchId == null ? SupplierLedgerMaths.signedOpening(t.openingBalance(), t.openingSide())
                : SupplierLedgerMaths.money(BigDecimal.ZERO);
        boolean openingRecorded = t.openingBalance() != null && t.openingSide() != null;

        List<Doc> before = from == null ? List.of() : scope.stream().filter(d -> d.date().isBefore(from)).toList();
        List<Doc> window = scope.stream().filter(d -> (from == null || !d.date().isBefore(from))
                && (to == null || !d.date().isAfter(to))).toList();
        BigDecimal windowOpening = partyOpening.add(SupplierLedgerMaths.net(before));
        List<Row> rows = SupplierLedgerMaths.rows(windowOpening, window);

        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal debited = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (Row r : rows) {
            billed = billed.add(r.credit());
            if (r.doc().type() == SupplierLedgerMaths.DocType.PAYMENT) {
                paid = paid.add(r.debit());
            } else {
                debited = debited.add(r.debit());
            }
        }
        BigDecimal closing = rows.isEmpty() ? windowOpening : rows.get(rows.size() - 1).balance();

        long total = rows.size();
        long offset = (long) page * size;
        List<LedgerEntry> pageRows = offset >= total ? List.of()
                : rows.subList((int) offset, (int) Math.min(total, offset + size)).stream()
                        .map(SupplierLedgerService::entry).toList();

        List<Doc> aged = scope.stream().filter(d -> !d.date().isAfter(asOf)).toList();
        Integer creditDays = t.creditDays();
        Ageing ageing = SupplierLedgerMaths.ageing(partyOpening, aged,
                d -> creditDays == null ? d.date() : d.date().plusDays(creditDays), asOf, properties.ageingBucketsDays(),
                SupplierLedgerMaths.applied(aged, loaded.payments()));

        return new SupplierLedger(new LedgerSupplier(supplier.id(), supplier.name(), supplier.gstin()),
                balance(windowOpening), openingRecorded, pageRows,
                new LedgerTotals(SupplierLedgerMaths.money(billed).toPlainString(),
                        SupplierLedgerMaths.money(debited).toPlainString(), SupplierLedgerMaths.money(paid).toPlainString(),
                        closing.abs().toPlainString(),
                        SupplierLedgerMaths.side(closing)),
                new LedgerAgeing(asOf, creditDays == null ? BASIS_INVOICE_DATE : BASIS_CREDIT_DAYS, creditDays,
                        ageing.buckets().stream().map(b -> new LedgerBucket(b.label(), b.fromDays(), b.toDays(),
                                b.amount().toPlainString())).toList(),
                        ageing.total().toPlainString(), ageing.unappliedCredit().toPlainString()),
                branches, notes(openingRecorded, branchId != null), page, size, total, pages(total, size));
    }

    private static LedgerEntry entry(Row r) {
        Doc d = r.doc();
        return new LedgerEntry(d.date(), d.type().name(), d.docNo(), d.id(), d.branchId(), d.branchName(),
                r.debit().toPlainString(), r.credit().toPlainString(), r.balance().abs().toPlainString(),
                SupplierLedgerMaths.side(r.balance()));
    }

    private static LedgerBalance balance(BigDecimal signed) {
        return new LedgerBalance(signed.abs().toPlainString(), SupplierLedgerMaths.side(signed));
    }

    /** Plain statements of what this statement is. The first one is always the payments note (the screen shows it as the banner). */
    private static List<String> notes(boolean openingRecorded, boolean branchFiltered) {
        List<String> notes = new ArrayList<>();
        notes.add("Payments recorded on the Payments page are included; reversed payments are not.");
        if (!openingRecorded) {
            notes.add("No opening balance is recorded for this supplier.");
        }
        if (branchFiltered) {
            notes.add("The opening balance belongs to the supplier, not to a branch, so a branch view leaves it out.");
        }
        notes.add("When ageing the outstanding, a payment goes to the bills it was allocated to, then debit notes and payments on account clear the oldest bills first.");
        return notes;
    }

    private void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null) {
            if (from.isAfter(to)) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_LEDGER_RANGE_INVALID",
                        "The From date must be on or before the To date.");
            }
            if (ChronoUnit.DAYS.between(from, to) + 1 > properties.maxRangeDays()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_LEDGER_RANGE_TOO_LONG",
                        "Choose a period of at most " + properties.maxRangeDays() + " days.");
            }
        }
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }
}
