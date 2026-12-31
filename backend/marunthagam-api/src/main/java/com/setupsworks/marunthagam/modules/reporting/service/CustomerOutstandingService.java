package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Ageing;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.OpenItem;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Settlement;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.party.api.OpeningBills;
import com.setupsworks.marunthagam.modules.returns.api.CreditNoteLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer outstanding (/masters/customers/[id]/outstanding, PTY-06 + ACC-09, customer side): which invoices of one
 * customer are still open and how old they are. The twin of {@link SupplierOutstandingService}: the same posted
 * documents as the customer ledger, the same FIFO ({@link CustomerLedgerMaths#settle}, which is
 * {@link SupplierLedgerMaths#settle}) and the same ageing buckets. Posted credit notes (not refunded) and a Cr opening
 * balance clear the oldest invoices first; a Dr opening balance has no date, so it is the oldest amount (mine,
 * Prakalya to confirm). Due date = invoice date + the customer's credit days (invoice date when none): the invoice's
 * own due date column is not built. Receipts (CustomerReceiptDocs) are taken off the invoices they name; the rest clears the oldest, so nothing is shown before
 * receipts; payment reminders (second half of ACC-09) are sent by PaymentReminderRunner. Read-only; needs
 * {@code party.outstanding.view}. A supplier, a doctor, an unknown id and another tenant's customer all answer the
 * same 404; a customer merged into another answers 200 with {@code mergedIntoId} and no invoices.
 * <p>
 * Totals and ageing cover every open invoice; only the invoice list is paged. The total outstanding equals the
 * customer ledger's closing balance for the same date and branch.
 */
@Service
public class CustomerOutstandingService {

    public static final String VIEW = SupplierOutstandingService.VIEW;

    private final CustomerTerms customers;
    private final SalesLedgerSource invoices;
    private final CreditNoteLedgerSource creditNotes;
    private final PermissionChecker permissions;
    private final SupplierLedgerProperties properties;
    private final Clock clock;
    private final OpeningBills openingBills;
    private final PartyAdjustmentDocs adjustments;
    private final CustomerReceiptDocs receipts;

    CustomerOutstandingService(CustomerTerms customers, SalesLedgerSource invoices, CreditNoteLedgerSource creditNotes,
            PermissionChecker permissions, SupplierLedgerProperties properties, Clock clock, OpeningBills openingBills,
            PartyAdjustmentDocs adjustments, CustomerReceiptDocs receipts) {
        this.receipts = receipts;
        this.adjustments = adjustments;
        this.openingBills = openingBills;
        this.customers = customers;
        this.invoices = invoices;
        this.creditNotes = creditNotes;
        this.permissions = permissions;
        this.properties = properties;
        this.clock = clock;
    }

    @Schema(name = "CustomerOutstandingCustomer")
    public record OutstandingCustomer(UUID id, String name, String gstin, String type, Integer creditDays,
            UUID mergedIntoId, String mergedIntoName) {
    }

    /** {@code side} is DR (the customer owes us), CR (we owe the customer) or NIL; {@code amount} is never negative. */
    @Schema(name = "CustomerOutstandingBalance")
    public record OutstandingBalance(String amount, String side) {
    }

    @Schema(name = "CustomerOutstandingInvoice")
    public record OutstandingInvoice(UUID docId, String docNo, LocalDate docDate, LocalDate dueDate, UUID branchId,
            String branchName, String invoiceAmount, String settledByCreditNotes, String openAmount, long daysOverdue,
            String bucketLabel) {
    }

    /** {@code overdue} + {@code notYetDue} = {@code outstanding} when the side is DR; {@code outstanding} is the whole balance as of the date; {@code overdueCount} is how many open invoices are past their due date (an undated opening balance is not one). */
    @Schema(name = "CustomerOutstandingTotals")
    public record OutstandingTotals(String invoiced, String creditNotes, String outstanding, String outstandingSide,
            String overdue, String notYetDue, String unappliedCredit, long overdueCount) {
    }

    @Schema(name = "CustomerOutstandingBucket")
    public record OutstandingBucket(String label, Integer fromDays, Integer toDays, String amount) {
    }

    @Schema(name = "CustomerOutstandingAgeing")
    public record OutstandingAgeing(List<OutstandingBucket> buckets, String total) {
    }

    @Schema(name = "CustomerOutstandingBranch")
    public record OutstandingBranch(UUID id, String name) {
    }

    @Schema(name = "CustomerOutstandingPage")
    public record CustomerOutstanding(OutstandingCustomer customer, LocalDate asOf, String basis,
            OutstandingBalance openingBalance, boolean openingRecorded, String openingStillOpen,
            List<OutstandingInvoice> invoices, OutstandingTotals totals, OutstandingAgeing ageing,
            List<OutstandingBranch> branches, List<String> notes, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public CustomerOutstanding outstanding(UUID customerId, LocalDate asOfParam, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        return compute(customerId, asOfParam, branchId, page, size);
    }

    /** The same figures without the permission check, for the payment-reminder job (it runs as the system, not as a person). */
    CustomerOutstanding compute(UUID customerId, LocalDate asOfParam, UUID branchId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerTerms.Terms customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        LocalDate asOf = SupplierBooks.resolveAsOf(asOfParam, clock);

        List<Doc> all = new ArrayList<>();
        invoices.postedInvoices(tenantId, customerId).forEach(i -> all.add(new Doc(DocType.SALES_INVOICE, i.id(),
                i.docNo(), i.docDate(), i.branchId(), i.branchName(), i.amount())));
        creditNotes.postedCreditNotes(tenantId, customerId).forEach(c -> all.add(new Doc(DocType.CREDIT_NOTE, c.id(),
                c.docNo(), c.docDate(), c.branchId(), c.branchName(), c.amount())));
        all.addAll(adjustments.forCustomer(tenantId, customerId));
        CustomerReceiptDocs.Receipts paid = receipts.forCustomer(tenantId, customerId);
        all.addAll(paid.docs());
        all.sort(CustomerLedgerMaths.ORDER);

        // The branch choices are the branches this customer has documents in, before any filter is applied.
        Map<UUID, String> branchNames = new LinkedHashMap<>();
        all.forEach(d -> branchNames.putIfAbsent(d.branchId(), d.branchName()));
        List<OutstandingBranch> branches = branchNames.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .map(e -> new OutstandingBranch(e.getKey(), e.getValue())).toList();

        List<Doc> scope = new ArrayList<>(branchId == null ? all : all.stream().filter(d -> branchId.equals(d.branchId())).toList());
        // The opening balance belongs to the customer, not to a branch: a branch view starts from nothing.
        BigDecimal opening = branchId == null
                ? CustomerLedgerMaths.signedOpening(customer.openingBalance(), customer.openingSide())
                : SupplierLedgerMaths.money(BigDecimal.ZERO);
        boolean openingRecorded = customer.openingBalance() != null && customer.openingSide() != null;
        Integer creditDays = customer.creditDays();
        List<Integer> edges = properties.ageingBucketsDays();

        // Imported opening bills carry their own dates: they are aged as invoices and the opening balance (their total)
        // is not counted again.
        Map<UUID, LocalDate> ownDue = new java.util.HashMap<>();
        if (branchId == null) {
            for (OpeningBills.Bill b : openingBills.list(tenantId, customerId)) {
                scope.add(new Doc(DocType.SALES_INVOICE, b.id(), b.billNo(), b.billDate(), null,
                        SupplierOutstandingService.OPENING_BILL, b.amount()));
                ownDue.put(b.id(), b.dueDate());
            }
            if (!ownDue.isEmpty()) {
                opening = SupplierLedgerMaths.money(BigDecimal.ZERO);
                scope.sort(CustomerLedgerMaths.ORDER);
            }
        }

        List<Doc> aged = scope.stream().filter(d -> !d.date().isAfter(asOf)).toList();
        java.util.function.Function<SupplierLedgerMaths.Doc, LocalDate> due = d -> ownDue.containsKey(d.id())
                ? ownDue.get(d.id()) : CustomerLedgerMaths.due(d.date(), creditDays);
        Settlement settlement = CustomerLedgerMaths.settle(opening, aged, due, paid.facts());
        Ageing ageing = CustomerLedgerMaths.ageing(opening, aged, due, asOf, edges, paid.facts());

        List<OutstandingInvoice> open = new ArrayList<>();
        BigDecimal openingStillOpen = SupplierLedgerMaths.money(BigDecimal.ZERO);
        for (OpenItem i : settlement.items()) {
            if (i.doc() == null) {
                openingStillOpen = i.open();
            } else if (i.open().signum() > 0) {
                SupplierLedgerMaths.Doc d = i.doc();
                open.add(new OutstandingInvoice(d.id(), d.docNo(), d.date(), i.due(), d.branchId(), d.branchName(),
                        i.amount().toPlainString(), i.settledByCredits().toPlainString(), i.open().toPlainString(),
                        SupplierLedgerMaths.daysOverdue(i.due(), asOf),
                        SupplierLedgerMaths.bucketLabel(i.due(), asOf, edges)));
            }
        }
        open.sort(Comparator.comparing(OutstandingInvoice::dueDate).thenComparing(OutstandingInvoice::docNo));

        BigDecimal invoiced = BigDecimal.ZERO;
        BigDecimal credited = BigDecimal.ZERO;
        for (Doc d : aged) {
            if (d.isDebit()) {
                invoiced = invoiced.add(d.amount());
            } else {
                credited = credited.add(d.amount());
            }
        }
        BigDecimal balance = opening.add(CustomerLedgerMaths.net(aged));
        BigDecimal notYetDue = ageing.buckets().get(0).amount();
        BigDecimal overdue = ageing.total().subtract(notYetDue);

        long total = open.size();
        long offset = (long) page * size;
        List<OutstandingInvoice> pageRows = offset >= total ? List.of()
                : open.subList((int) offset, (int) Math.min(total, offset + size));

        return new CustomerOutstanding(new OutstandingCustomer(customerId, customer.name(), customer.gstin(),
                customer.type(), creditDays, customer.mergedIntoId(), customer.mergedIntoName()),
                asOf, creditDays == null ? SupplierLedgerService.BASIS_INVOICE_DATE : SupplierLedgerService.BASIS_CREDIT_DAYS,
                new OutstandingBalance(opening.abs().toPlainString(), CustomerLedgerMaths.side(opening)), openingRecorded,
                openingStillOpen.toPlainString(), pageRows,
                new OutstandingTotals(SupplierLedgerMaths.money(invoiced).toPlainString(),
                        SupplierLedgerMaths.money(credited).toPlainString(), balance.abs().toPlainString(),
                        CustomerLedgerMaths.side(balance), SupplierLedgerMaths.money(overdue).toPlainString(),
                        notYetDue.toPlainString(), ageing.unappliedCredit().toPlainString(),
                        open.stream().filter(i -> i.daysOverdue() > 0).count()),
                new OutstandingAgeing(ageing.buckets().stream().map(b -> new OutstandingBucket(b.label(), b.fromDays(),
                        b.toDays(), b.amount().toPlainString())).toList(), ageing.total().toPlainString()),
                branches, notes(openingRecorded, branchId != null, openingStillOpen, opening),
                page, size, total, (int) ((total + size - 1) / size));
    }

    /** Plain statements of what this view is not. The first one is always the receipts note (the screen shows it as the banner). */
    private static List<String> notes(boolean openingRecorded, boolean branchFiltered, BigDecimal openingStillOpen,
            BigDecimal opening) {
        List<String> notes = new ArrayList<>();
        notes.add("Receipts and money paid when the bill was made are taken off; reversed receipts are not counted.");
        if (!openingRecorded) {
            notes.add("No opening balance is recorded for this customer.");
        }
        if (branchFiltered) {
            notes.add("The opening balance belongs to the customer, not to a branch, so a branch view leaves it out.");
        }
        if (openingStillOpen.signum() > 0) {
            notes.add("The customer's opening balance has no date, so it counts as the oldest amount: it is not an invoice, "
                    + "and sits in the oldest age bucket until it is cleared.");
        }
        if (opening.signum() < 0) {
            notes.add("The customer's opening balance is Cr (you owe them), so it clears the oldest invoices first.");
        }
        notes.add("Credit notes clear the oldest invoices first, so an invoice's open amount is its amount less the credit notes applied. Credit notes settled by refund are left out.");
        notes.add("Payment reminders for a customer are set on the customer's page.");
        return notes;
    }
}
