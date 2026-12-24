package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.OpeningBills;
import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Ageing;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.OpenItem;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Settlement;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Supplier outstanding (/masters/suppliers/[id]/outstanding, PTY-06 + ACC-09): which bills of one supplier are still
 * open and how old they are. The same posted documents, the same FIFO and the same ageing buckets as the supplier
 * ledger ({@link SupplierLedgerMaths#settle}); this view lists the OPEN BILLS, not the statement. A payment is taken
 * off the bills it was allocated to FIRST (Payments page); then debit notes and the part of a payment that was not
 * allocated (on account) clear the oldest bills (mine, Prakalya to confirm). Reversed payments do not count. Vouchers
 * and journals do not exist yet. Payment reminders (second half of ACC-09) need a messaging provider: not built.
 * Read-only;
 * needs {@code party.outstanding.view}. A customer, a doctor, an unknown id and another tenant's supplier all answer
 * the same 404.
 * <p>
 * Totals and ageing cover every open bill; only the bill list is paged.
 */
@Service
public class SupplierOutstandingService {

    public static final String VIEW = "party.outstanding.view";
    static final String OPENING_BILL = "Opening bill";

    private final SupplierBooks books;
    private final PermissionChecker permissions;
    private final SupplierLedgerProperties properties;
    private final OpeningBills openingBills;

    SupplierOutstandingService(SupplierBooks books, PermissionChecker permissions, SupplierLedgerProperties properties,
            OpeningBills openingBills) {
        this.openingBills = openingBills;
        this.books = books;
        this.permissions = permissions;
        this.properties = properties;
    }

    @Schema(name = "SupplierOutstandingSupplier")
    public record OutstandingSupplier(UUID id, String name, String gstin, Integer creditDays) {
    }

    /** {@code side} is CR (we owe the supplier), DR (the supplier owes us) or NIL; {@code amount} is never negative. */
    @Schema(name = "SupplierOutstandingBalance")
    public record OutstandingBalance(String amount, String side) {
    }

    @Schema(name = "SupplierOutstandingBill")
    public record OutstandingBill(UUID docId, String docNo, LocalDate docDate, LocalDate dueDate, UUID branchId,
            String branchName, String billAmount, String paidByPayments, String settledByDebitNotes, String openAmount,
            long daysOverdue, String bucketLabel) {
    }

    /** {@code overdue} + {@code notYetDue} = {@code outstanding} when the side is CR; {@code outstanding} is the whole balance as of the date. */
    @Schema(name = "SupplierOutstandingTotals")
    public record OutstandingTotals(String billed, String debitNotes, String payments, String outstanding, String outstandingSide,
            String overdue, String notYetDue, String unappliedCredit) {
    }

    @Schema(name = "SupplierOutstandingBucket")
    public record OutstandingBucket(String label, Integer fromDays, Integer toDays, String amount) {
    }

    @Schema(name = "SupplierOutstandingAgeing")
    public record OutstandingAgeing(List<OutstandingBucket> buckets, String total) {
    }

    @Schema(name = "SupplierOutstandingBranch")
    public record OutstandingBranch(UUID id, String name) {
    }

    @Schema(name = "SupplierOutstandingPage")
    public record SupplierOutstanding(OutstandingSupplier supplier, LocalDate asOf, String basis,
            OutstandingBalance openingBalance, boolean openingRecorded, String openingStillOpen,
            List<OutstandingBill> bills, OutstandingTotals totals, OutstandingAgeing ageing,
            List<OutstandingBranch> branches, List<String> notes, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public SupplierOutstanding outstanding(UUID supplierId, LocalDate asOfParam, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        return compute(supplierId, asOfParam, branchId, page, size);
    }

    /** The same figures without the permission check, for the payment-reminder job (it runs as the system, not as a person). */
    SupplierOutstanding compute(UUID supplierId, LocalDate asOfParam, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierBooks.Books loaded = books.load(tenantId, supplierId);
        SupplierRef supplier = loaded.supplier();
        SupplierTerms.Terms t = loaded.terms();
        LocalDate asOf = books.asOf(asOfParam);
        List<Doc> all = loaded.docs();

        // The branch choices are the branches this supplier has documents in, before any filter is applied.
        Map<UUID, String> branchNames = new LinkedHashMap<>();
        all.forEach(d -> branchNames.putIfAbsent(d.branchId(), d.branchName()));
        List<OutstandingBranch> branches = branchNames.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .map(e -> new OutstandingBranch(e.getKey(), e.getValue())).toList();

        List<Doc> scope = new ArrayList<>(branchId == null ? all : all.stream().filter(d -> branchId.equals(d.branchId())).toList());
        // The opening balance belongs to the supplier, not to a branch: a branch view starts from nothing.
        BigDecimal opening = branchId == null ? SupplierLedgerMaths.signedOpening(t.openingBalance(), t.openingSide())
                : SupplierLedgerMaths.money(BigDecimal.ZERO);
        boolean openingRecorded = t.openingBalance() != null && t.openingSide() != null;
        Integer creditDays = t.creditDays();
        List<Integer> edges = properties.ageingBucketsDays();

        // Imported opening bills carry their own dates: they are aged as bills and the opening balance (their total)
        // is not counted again.
        Map<UUID, LocalDate> ownDue = new java.util.HashMap<>();
        if (branchId == null) {
            for (OpeningBills.Bill b : openingBills.list(tenantId, supplierId)) {
                scope.add(new Doc(SupplierLedgerMaths.DocType.PURCHASE_INVOICE, b.id(), b.billNo(), b.billDate(), null,
                        OPENING_BILL, b.amount()));
                ownDue.put(b.id(), b.dueDate());
            }
            if (!ownDue.isEmpty()) {
                opening = SupplierLedgerMaths.money(BigDecimal.ZERO);
                scope.sort(SupplierLedgerMaths.ORDER);
            }
        }

        List<Doc> aged = scope.stream().filter(d -> !d.date().isAfter(asOf)).toList();
        java.util.function.Function<Doc, LocalDate> due = d -> ownDue.containsKey(d.id()) ? ownDue.get(d.id())
                : creditDays == null ? d.date() : d.date().plusDays(creditDays);
        SupplierLedgerMaths.Applied applied = SupplierLedgerMaths.applied(aged, loaded.payments());
        Settlement settlement = SupplierLedgerMaths.settle(opening, aged, due, applied);
        Ageing ageing = SupplierLedgerMaths.ageing(opening, aged, due, asOf, edges, applied);

        List<OutstandingBill> open = new ArrayList<>();
        BigDecimal openingStillOpen = SupplierLedgerMaths.money(BigDecimal.ZERO);
        for (OpenItem i : settlement.items()) {
            if (i.doc() == null) {
                openingStillOpen = i.open();
            } else if (i.open().signum() > 0) {
                Doc d = i.doc();
                open.add(new OutstandingBill(d.id(), d.docNo(), d.date(), i.due(), d.branchId(), d.branchName(),
                        i.amount().toPlainString(), i.paid().toPlainString(), i.settledByCredits().toPlainString(),
                        i.open().toPlainString(),
                        SupplierLedgerMaths.daysOverdue(i.due(), asOf),
                        SupplierLedgerMaths.bucketLabel(i.due(), asOf, edges)));
            }
        }
        open.sort(Comparator.comparing(OutstandingBill::dueDate).thenComparing(OutstandingBill::docNo));

        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal debited = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        for (Doc d : aged) {
            if (d.isCredit()) {
                billed = billed.add(d.amount());
            } else if (d.type() == SupplierLedgerMaths.DocType.PAYMENT) {
                paid = paid.add(d.amount());
            } else {
                debited = debited.add(d.amount());
            }
        }
        BigDecimal balance = opening.add(SupplierLedgerMaths.net(aged));
        BigDecimal notYetDue = ageing.buckets().get(0).amount();
        BigDecimal overdue = ageing.total().subtract(notYetDue);

        long total = open.size();
        long offset = (long) page * size;
        List<OutstandingBill> pageRows = offset >= total ? List.of()
                : open.subList((int) offset, (int) Math.min(total, offset + size));

        return new SupplierOutstanding(new OutstandingSupplier(supplier.id(), supplier.name(), supplier.gstin(), creditDays),
                asOf, creditDays == null ? SupplierLedgerService.BASIS_INVOICE_DATE : SupplierLedgerService.BASIS_CREDIT_DAYS,
                new OutstandingBalance(opening.abs().toPlainString(), SupplierLedgerMaths.side(opening)), openingRecorded,
                openingStillOpen.toPlainString(), pageRows,
                new OutstandingTotals(SupplierLedgerMaths.money(billed).toPlainString(),
                        SupplierLedgerMaths.money(debited).toPlainString(), SupplierLedgerMaths.money(paid).toPlainString(),
                        balance.abs().toPlainString(),
                        SupplierLedgerMaths.side(balance), SupplierLedgerMaths.money(overdue).toPlainString(),
                        notYetDue.toPlainString(), ageing.unappliedCredit().toPlainString()),
                new OutstandingAgeing(ageing.buckets().stream().map(b -> new OutstandingBucket(b.label(), b.fromDays(),
                        b.toDays(), b.amount().toPlainString())).toList(), ageing.total().toPlainString()),
                branches, notes(openingRecorded, branchId != null, openingStillOpen, opening),
                page, size, total, (int) ((total + size - 1) / size));
    }

    /** Plain statements of what this view is not. The first one is always the payments note (the screen shows it as the banner). */
    private static List<String> notes(boolean openingRecorded, boolean branchFiltered, BigDecimal openingStillOpen,
            BigDecimal opening) {
        List<String> notes = new ArrayList<>();
        notes.add("Payments recorded on the Payments page are included; reversed payments are not.");
        if (!openingRecorded) {
            notes.add("No opening balance is recorded for this supplier.");
        }
        if (branchFiltered) {
            notes.add("The opening balance belongs to the supplier, not to a branch, so a branch view leaves it out.");
        }
        if (openingStillOpen.signum() > 0) {
            notes.add("The supplier's opening balance has no date, so it counts as the oldest amount: it is not a bill, "
                    + "and sits in the oldest age bucket until it is cleared.");
        }
        if (opening.signum() < 0) {
            notes.add("The supplier's opening balance is Dr (they owe you), so it clears the oldest bills first.");
        }
        notes.add("A payment is taken off the bills it was allocated to first; then debit notes and payments on account clear the oldest bills, so a bill's open amount is its amount less both.");
        notes.add("Payment reminders are not available yet: they need a messaging provider.");
        return notes;
    }
}
