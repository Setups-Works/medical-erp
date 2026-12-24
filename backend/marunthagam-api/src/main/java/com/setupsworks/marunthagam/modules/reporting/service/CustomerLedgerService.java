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
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Row;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.returns.api.CreditNoteLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The customer ledger (/masters/customers/[id]/ledger, PTY-06, customer side): a statement of what one customer owes the
 * business, built from POSTED sales invoices made out to the customer (Dr) and POSTED credit notes given to the customer
 * (Cr), oldest first with a running balance, plus the customer's opening balance when one is recorded. Drafts, cancelled
 * invoices and notes, refunded credit notes and walk-in bills are not listed and not counted. Receipts and money paid at billing are
 * credits. Read-only; needs {@code party.ledger.view} (the
 * supplier ledger's permission). A supplier, a doctor, an unknown id and another tenant's customer all answer the same
 * 404; a customer merged into another answers 200 with {@code mergedIntoId} and nothing to list (its documents moved
 * to the survivor). The maths is in {@link CustomerLedgerMaths}.
 * <p>
 * Reads every posted document of the customer into memory so that a page's running balance is always right.
 */
@Service
public class CustomerLedgerService {

    public static final String VIEW = SupplierLedgerService.VIEW;

    private final CustomerTerms customers;
    private final SalesLedgerSource invoices;
    private final CreditNoteLedgerSource creditNotes;
    private final PermissionChecker permissions;
    private final SupplierLedgerProperties properties;
    private final PartyAdjustmentDocs adjustments;
    private final CustomerReceiptDocs receipts;

    CustomerLedgerService(CustomerTerms customers, SalesLedgerSource invoices, CreditNoteLedgerSource creditNotes,
            PermissionChecker permissions, SupplierLedgerProperties properties, PartyAdjustmentDocs adjustments,
            CustomerReceiptDocs receipts) {
        this.receipts = receipts;
        this.adjustments = adjustments;
        this.customers = customers;
        this.invoices = invoices;
        this.creditNotes = creditNotes;
        this.permissions = permissions;
        this.properties = properties;
    }

    @Schema(name = "CustomerLedgerCustomer")
    public record LedgerCustomer(UUID id, String name, String gstin, String type, UUID mergedIntoId, String mergedIntoName) {
    }

    /** {@code side} is DR (the customer owes us), CR (we owe the customer) or NIL (zero); {@code amount} is never negative. */
    @Schema(name = "CustomerLedgerBalance")
    public record LedgerBalance(String amount, String side) {
    }

    @Schema(name = "CustomerLedgerEntry")
    public record LedgerEntry(LocalDate date, String docType, String docNo, UUID docId, UUID branchId, String branchName,
            String debit, String credit, String balance, String balanceSide) {
    }

    @Schema(name = "CustomerLedgerTotals")
    public record LedgerTotals(String invoiced, String creditNotes, String outstanding, String outstandingSide) {
    }

    @Schema(name = "CustomerLedgerBranch")
    public record LedgerBranch(UUID id, String name) {
    }

    @Schema(name = "CustomerLedgerPage")
    public record CustomerLedger(LedgerCustomer customer, LedgerBalance openingBalance, boolean openingRecorded,
            List<LedgerEntry> entries, LedgerTotals totals, List<LedgerBranch> branches, List<String> notes, int page,
            int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public CustomerLedger ledger(UUID customerId, LocalDate from, LocalDate to, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerTerms.Terms customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        checkRange(from, to);

        List<Doc> all = new ArrayList<>();
        invoices.postedInvoices(tenantId, customerId).forEach(i -> all.add(new Doc(DocType.SALES_INVOICE, i.id(),
                i.docNo(), i.docDate(), i.branchId(), i.branchName(), i.amount())));
        creditNotes.postedCreditNotes(tenantId, customerId).forEach(c -> all.add(new Doc(DocType.CREDIT_NOTE, c.id(),
                c.docNo(), c.docDate(), c.branchId(), c.branchName(), c.amount())));
        all.addAll(adjustments.forCustomer(tenantId, customerId));
        all.addAll(receipts.forCustomer(tenantId, customerId).docs());
        all.sort(CustomerLedgerMaths.ORDER);

        // The branch choices are the branches this customer has documents in, before any filter is applied.
        Map<UUID, String> branchNames = new LinkedHashMap<>();
        all.forEach(d -> branchNames.putIfAbsent(d.branchId(), d.branchName()));
        List<LedgerBranch> branches = branchNames.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .map(e -> new LedgerBranch(e.getKey(), e.getValue())).toList();

        List<Doc> scope = branchId == null ? all : all.stream().filter(d -> branchId.equals(d.branchId())).toList();
        // The opening balance belongs to the customer, not to a branch: a branch view starts from nothing.
        BigDecimal partyOpening = branchId == null
                ? CustomerLedgerMaths.signedOpening(customer.openingBalance(), customer.openingSide())
                : SupplierLedgerMaths.money(BigDecimal.ZERO);
        boolean openingRecorded = customer.openingBalance() != null && customer.openingSide() != null;

        List<Doc> before = from == null ? List.of() : scope.stream().filter(d -> d.date().isBefore(from)).toList();
        List<Doc> window = scope.stream().filter(d -> (from == null || !d.date().isBefore(from))
                && (to == null || !d.date().isAfter(to))).toList();
        BigDecimal windowOpening = partyOpening.add(CustomerLedgerMaths.net(before));
        List<Row> rows = CustomerLedgerMaths.rows(windowOpening, window);

        BigDecimal invoiced = BigDecimal.ZERO;
        BigDecimal credited = BigDecimal.ZERO;
        for (Row r : rows) {
            invoiced = invoiced.add(r.debit());
            credited = credited.add(r.credit());
        }
        BigDecimal closing = rows.isEmpty() ? windowOpening : rows.get(rows.size() - 1).balance();

        long total = rows.size();
        long offset = (long) page * size;
        List<LedgerEntry> pageRows = offset >= total ? List.of()
                : rows.subList((int) offset, (int) Math.min(total, offset + size)).stream()
                        .map(CustomerLedgerService::entry).toList();

        return new CustomerLedger(new LedgerCustomer(customerId, customer.name(), customer.gstin(), customer.type(),
                customer.mergedIntoId(), customer.mergedIntoName()),
                balance(windowOpening), openingRecorded, pageRows,
                new LedgerTotals(SupplierLedgerMaths.money(invoiced).toPlainString(),
                        SupplierLedgerMaths.money(credited).toPlainString(), closing.abs().toPlainString(),
                        CustomerLedgerMaths.side(closing)),
                branches, notes(openingRecorded, branchId != null), page, size, total,
                pages(total, size));
    }

    private static LedgerEntry entry(Row r) {
        Doc d = r.doc();
        return new LedgerEntry(d.date(), d.type().name(), d.docNo(), d.id(), d.branchId(), d.branchName(),
                r.debit().toPlainString(), r.credit().toPlainString(), r.balance().abs().toPlainString(),
                CustomerLedgerMaths.side(r.balance()));
    }

    private static LedgerBalance balance(BigDecimal signed) {
        return new LedgerBalance(signed.abs().toPlainString(), CustomerLedgerMaths.side(signed));
    }

    /** Plain statements of what this statement is. The first one is always the receipts note (the screen shows it as the banner). */
    private static List<String> notes(boolean openingRecorded, boolean branchFiltered) {
        List<String> notes = new ArrayList<>();
        notes.add("Receipts and money paid when the bill was made are included; reversed receipts are not.");
        if (!openingRecorded) {
            notes.add("No opening balance is recorded for this customer.");
        }
        if (branchFiltered) {
            notes.add("The opening balance belongs to the customer, not to a branch, so a branch view leaves it out.");
        }
        notes.add("Contra vouchers (a credit) and interest notes (a debit) are listed with the invoices and credit notes.");
        notes.add("Every posted invoice made out to this customer counts as owed; bills with no customer on them are not listed. Credit notes settled by refund are left out.");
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
