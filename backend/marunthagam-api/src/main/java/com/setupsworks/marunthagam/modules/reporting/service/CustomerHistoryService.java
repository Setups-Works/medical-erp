package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.history.RefillPatternMaths;
import com.setupsworks.marunthagam.common.history.RefillPatternMaths.Purchase;
import com.setupsworks.marunthagam.common.history.RefillPatternMaths.Refill;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.modules.compliance.api.InvoicePrescriptions;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerCard;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerOutstandingService.CustomerOutstanding;
import com.setupsworks.marunthagam.modules.returns.api.CustomerCreditNotes;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer history, "customer 360" (/crm/customers/[id], CRM-01): one retail customer's bills, returns, prescriptions
 * and prescribers, outstanding and refill pattern. Lives in reporting because it reads sales, returns, compliance and
 * party through their {@code api} facades only.
 * <p>
 * Who sees what (permissions, never role names): the page needs {@code party.customer.view}; bills and the figures
 * need {@code sales.invoice.view}; returns need {@code returns.sales.view}; the prescription section needs
 * {@code compliance.prescription.view} and is simply absent (flag {@code prescriptionsVisible = false}) without it;
 * the outstanding card needs {@code party.outstanding.view}. Everything about bills, returns and prescriptions is
 * limited to the branches the viewer works at; the outstanding balance is account-wide, so it is shown only to a person
 * who works at every branch (mine, Prakalya to confirm).
 * <p>
 * Only retail customers (type CUSTOMER) have a history: a retailer, supplier, doctor, unknown id and another tenant's
 * customer all answer PARTY_CUSTOMER_NOT_FOUND (404). A customer merged into another answers 200 with
 * {@code mergedIntoId} and nothing to list. Prescriptions have no customer of their own: they count as the customer's
 * only through the sale they were linked to (POS-06). Prescription reads follow the prescription list's rules (closed
 * purpose, access event per prescription shown, audit with the purpose only).
 */
@Service
public class CustomerHistoryService {

    static final String CUSTOMER_VIEW = "party.customer.view";
    static final String INVOICE_VIEW = "sales.invoice.view";
    static final String RETURNS_VIEW = "returns.sales.view";
    private static final int MONEY_SCALE = 4;

    private final CustomerCard cards;
    private final CustomerPurchases purchases;
    private final CustomerCreditNotes creditNotes;
    private final InvoicePrescriptions prescriptions;
    private final CustomerOutstandingService outstandingService;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final PermissionChecker permissions;
    private final CustomerHistoryProperties properties;
    private final Clock clock;

    CustomerHistoryService(CustomerCard cards, CustomerPurchases purchases, CustomerCreditNotes creditNotes,
            InvoicePrescriptions prescriptions, CustomerOutstandingService outstandingService,
            BranchAccess branchAccess, BranchDirectory branchDirectory, PermissionChecker permissions,
            CustomerHistoryProperties properties, Clock clock) {
        this.cards = cards;
        this.purchases = purchases;
        this.creditNotes = creditNotes;
        this.prescriptions = prescriptions;
        this.outstandingService = outstandingService;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.permissions = permissions;
        this.properties = properties;
        this.clock = clock;
    }

    @Schema(name = "CustomerHistoryCustomer")
    public record HistoryCustomer(UUID id, String code, String name, String phone, String groupName,
            Integer creditDays, String creditLimit, boolean active, UUID mergedIntoId, String mergedIntoName) {
    }

    /**
     * {@code totalBilled} = posted invoices minus posted credit notes (a refunded note counts too: it is money given
     * back); {@code averageBill} = invoices / bills. Dates are null when there is no bill. Money: 4 decimals.
     */
    @Schema(name = "CustomerHistoryFigures")
    public record HistoryFigures(long billCount, String invoicedTotal, long returnCount, String creditNotesTotal,
            String totalBilled, String averageBill, LocalDate firstPurchaseDate, LocalDate lastPurchaseDate) {
    }

    /** As of {@code asOf}; {@code amount} is never negative and {@code side} says DR (owes us), CR or NIL. */
    @Schema(name = "CustomerHistoryOutstanding")
    public record HistoryOutstanding(String amount, String side, String overdue, LocalDate asOf) {
    }

    @Schema(name = "CustomerHistoryRefillItem")
    public record HistoryRefillItem(UUID itemId, String itemName, int purchases, LocalDate lastPurchaseDate,
            int typicalGapDays, LocalDate expectedNext) {
    }

    @Schema(name = "CustomerHistoryRefill")
    public record HistoryRefill(LocalDate windowFrom, LocalDate windowTo, int windowMonths, int minPurchases, int top,
            List<HistoryRefillItem> items) {
    }

    @Schema(name = "CustomerHistoryAccess")
    public record HistoryAccess(boolean billsVisible, boolean returnsVisible, boolean prescriptionsVisible,
            boolean outstandingVisible, boolean branchLimited) {
    }

    @Schema(name = "CustomerHistorySummary")
    public record Summary(HistoryCustomer customer, HistoryFigures figures, HistoryOutstanding outstanding,
            HistoryRefill refill, HistoryAccess access, List<String> notes) {
    }

    @Schema(name = "CustomerHistoryBill")
    public record HistoryBill(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String total,
            String paymentMode) {
    }

    @Schema(name = "CustomerHistoryBillPage")
    public record BillPage(UUID customerId, UUID mergedIntoId, LocalDate from, LocalDate to, List<HistoryBill> items,
            String filteredTotal, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CustomerHistoryReturn")
    public record HistoryReturn(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
            String total, String settleMode) {
    }

    @Schema(name = "CustomerHistoryReturnPage")
    public record ReturnPage(UUID customerId, UUID mergedIntoId, LocalDate from, LocalDate to,
            List<HistoryReturn> items, String filteredTotal, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CustomerHistoryPrescription")
    public record HistoryPrescription(UUID id, LocalDate rxDate, String schedule, String rxNumber, UUID branchId,
            UUID invoiceId, String invoiceNumber, UUID doctorId, String doctorName) {
    }

    @Schema(name = "CustomerHistoryDoctor")
    public record HistoryDoctor(UUID doctorId, String doctorName, long prescriptions) {
    }

    @Schema(name = "CustomerHistoryPrescriptionPage")
    public record PrescriptionPage(UUID customerId, UUID mergedIntoId, String purpose, List<HistoryPrescription> items,
            List<HistoryDoctor> doctors, long withoutDoctor, int page, int size, long totalItems, int totalPages) {
    }

    /** The branches the viewer works at, and whether that is every branch of the business. */
    private record Scope(List<UUID> usable, boolean allBranches) {
    }

    @Transactional(readOnly = true)
    public Summary summary(UUID customerId) {
        permissions.require(CUSTOMER_VIEW);
        permissions.require(INVOICE_VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerCard.Card card = card(tenantId, customerId);
        Scope scope = scope(tenantId);
        boolean merged = card.mergedIntoId() != null;
        boolean mayOutstanding = permissions.has(CustomerOutstandingService.VIEW) && scope.allBranches();
        HistoryAccess access = new HistoryAccess(true, permissions.has(RETURNS_VIEW), prescriptions.mayView(),
                mayOutstanding, !scope.allBranches());

        BigDecimal zero = money(BigDecimal.ZERO);
        HistoryFigures figures = new HistoryFigures(0, zero.toPlainString(), 0, zero.toPlainString(),
                zero.toPlainString(), zero.toPlainString(), null, null);
        HistoryOutstanding outstanding = null;
        LocalDate today = SupplierBooks.resolveAsOf(null, clock);
        LocalDate from = today.minusMonths(properties.refillWindowMonths());
        List<HistoryRefillItem> refill = List.of();
        if (!merged) {
            CustomerPurchases.BillTotals bills = purchases.totals(tenantId, customerId, scope.usable());
            CustomerCreditNotes.NoteTotals notes = creditNotes.totals(tenantId, customerId, scope.usable());
            BigDecimal invoiced = bills.total();
            BigDecimal average = bills.count() == 0 ? BigDecimal.ZERO
                    : invoiced.divide(BigDecimal.valueOf(bills.count()), MONEY_SCALE, RoundingMode.HALF_UP);
            figures = new HistoryFigures(bills.count(), money(invoiced).toPlainString(), notes.count(),
                    money(notes.total()).toPlainString(), money(invoiced.subtract(notes.total())).toPlainString(),
                    money(average).toPlainString(), bills.firstDate(), bills.lastDate());
            if (mayOutstanding) {
                CustomerOutstanding o = outstandingService.outstanding(customerId, null, null, 0, 1);
                outstanding = new HistoryOutstanding(o.totals().outstanding(), o.totals().outstandingSide(),
                        o.totals().overdue(), o.asOf());
            }
            List<Purchase> bought = purchases.purchasedItems(tenantId, customerId, scope.usable(), from, today).stream()
                    .map(p -> new Purchase(p.itemId(), p.itemName(), p.docDate())).toList();
            refill = RefillPatternMaths.compute(bought, properties.refillMinPurchases(), properties.refillTop())
                    .stream().map(CustomerHistoryService::refillItem).toList();
        }
        return new Summary(new HistoryCustomer(customerId, card.code(), card.name(), card.phone(), card.groupName(),
                card.creditDays(), card.creditLimit() == null ? null : money(card.creditLimit()).toPlainString(),
                card.active(), card.mergedIntoId(), card.mergedIntoName()),
                figures, outstanding,
                new HistoryRefill(from, today, properties.refillWindowMonths(), properties.refillMinPurchases(),
                        properties.refillTop(), refill),
                access, notes(merged, scope, mayOutstanding));
    }

    @Transactional(readOnly = true)
    public BillPage bills(UUID customerId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(CUSTOMER_VIEW);
        permissions.require(INVOICE_VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerCard.Card card = card(tenantId, customerId);
        checkRange(from, to);
        if (card.mergedIntoId() != null) {
            return new BillPage(customerId, card.mergedIntoId(), from, to, List.of(), money(BigDecimal.ZERO).toPlainString(),
                    page, size, 0, 0);
        }
        CustomerPurchases.BillPage found = purchases.bills(tenantId, customerId, scope(tenantId).usable(), from, to,
                offset(page, size), size);
        return new BillPage(customerId, null, from, to, found.items().stream().map(b -> new HistoryBill(b.id(),
                b.docNo(), b.docDate(), b.branchId(), b.branchName(), money(b.total()).toPlainString(), b.paymentMode()))
                .toList(), money(found.filteredTotal()).toPlainString(), page, size, found.totalItems(),
                pages(found.totalItems(), size));
    }

    @Transactional(readOnly = true)
    public ReturnPage returns(UUID customerId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(CUSTOMER_VIEW);
        permissions.require(RETURNS_VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerCard.Card card = card(tenantId, customerId);
        checkRange(from, to);
        if (card.mergedIntoId() != null) {
            return new ReturnPage(customerId, card.mergedIntoId(), from, to, List.of(),
                    money(BigDecimal.ZERO).toPlainString(), page, size, 0, 0);
        }
        CustomerCreditNotes.NotePage found = creditNotes.notes(tenantId, customerId, scope(tenantId).usable(), from, to,
                offset(page, size), size);
        return new ReturnPage(customerId, null, from, to, found.items().stream().map(n -> new HistoryReturn(n.id(),
                n.docNo(), n.docDate(), n.branchId(), n.branchName(), money(n.total()).toPlainString(), n.settleMode()))
                .toList(), money(found.filteredTotal()).toPlainString(), page, size, found.totalItems(),
                pages(found.totalItems(), size));
    }

    /** Writable on purpose: the compliance facade appends one access event per prescription shown. */
    @Transactional
    public PrescriptionPage prescriptions(UUID customerId, String purpose, int page, int size) {
        permissions.require(CUSTOMER_VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerCard.Card card = card(tenantId, customerId);
        boolean merged = card.mergedIntoId() != null;
        Scope scope = scope(tenantId);
        // A merged customer lists nothing, but the permission and the purpose are still checked (and nothing is opened).
        List<UUID> invoiceIds = merged ? List.of() : purchases.invoiceIds(tenantId, customerId, scope.usable());
        InvoicePrescriptions.Result found = prescriptions.forInvoices(tenantId, invoiceIds, purpose,
                offset(page, size), size);
        return new PrescriptionPage(customerId, card.mergedIntoId(), purpose == null ? null : purpose.trim().toUpperCase(java.util.Locale.ROOT),
                found.items().stream().map(i -> new HistoryPrescription(i.id(), i.rxDate(), i.schedule(), i.rxNumber(),
                        i.branchId(), i.invoiceId(), i.invoiceNumber(), i.doctorId(), i.doctorName())).toList(),
                found.doctors().stream().map(d -> new HistoryDoctor(d.doctorId(), d.doctorName(), d.prescriptions()))
                        .toList(),
                found.withoutDoctor(), page, size, found.totalItems(), pages(found.totalItems(), size));
    }

    private CustomerCard.Card card(UUID tenantId, UUID customerId) {
        return cards.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
    }

    private Scope scope(UUID tenantId) {
        List<UUID> all = branchDirectory.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        UUID actor = TenantContext.userId().orElse(null);
        List<UUID> usable = branchAccess.usable(tenantId, actor, all).stream().filter(all::contains).toList();
        return new Scope(usable, usable.size() == all.size());
    }

    private static HistoryRefillItem refillItem(Refill r) {
        return new HistoryRefillItem(r.itemId(), r.itemName(), r.purchases(), r.lastPurchaseDate(), r.typicalGapDays(),
                r.expectedNext());
    }

    /** Plain statements of what the page is. */
    private List<String> notes(boolean merged, Scope scope, boolean outstandingShown) {
        List<String> notes = new ArrayList<>();
        if (merged) {
            notes.add("This customer was merged into another one. Its bills and returns are listed under that customer.");
            return notes;
        }
        notes.add("Bills are posted invoices made out to this customer. Drafts, cancelled invoices and walk-in bills are not counted.");
        notes.add("Returns are posted credit notes given to this customer, including those paid back as a refund. Total billed is invoices minus credit notes.");
        notes.add("Prescriptions belong to a customer only through the sale they were linked to.");
        notes.add("The refill pattern shows how often a medicine was bought on different days in the last "
                + properties.refillWindowMonths() + " months (" + properties.refillMinPurchases()
                + " or more purchases). It is a record of the past, not a forecast. Cash and credit bills are not told apart.");
        if (!scope.allBranches()) {
            notes.add("Only the branches you work at are included.");
        }
        if (!outstandingShown) {
            notes.add("The outstanding balance is shown only to people who may see outstanding amounts and work at every branch.");
        }
        return notes;
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_HISTORY_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
    }

    private static BigDecimal money(BigDecimal v) {
        return SupplierLedgerMaths.money(v);
    }

    private static int offset(int page, int size) {
        long offset = (long) page * size;
        return offset > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) offset;
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }
}
