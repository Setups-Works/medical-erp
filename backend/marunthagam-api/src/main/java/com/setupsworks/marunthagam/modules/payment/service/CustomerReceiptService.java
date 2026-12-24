package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.payment.api.CollectorScope;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices.Open;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceiptStatus;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore.Allocation;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore.Filter;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore.Header;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore.NewReceipt;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup.ModeRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer receipts (ACC-01): money received from a customer, optionally allocated to open invoices, the rest on
 * account. A recorded receipt is never edited or deleted (a trigger too): a cheque is marked CLEARED, a wrong receipt is
 * REVERSED (final) and recorded again. The twin of {@link SupplierPaymentService}, with the same settings
 * ({@code meno.payment.*}); the open amount comes from the same maths as the Customer outstanding page. All writes of one
 * customer run under one advisory lock, inside one transaction with the audit entry and the voucher.
 */
@Service
public class CustomerReceiptService {

    public static final String VIEW = "payment.customer.view";
    public static final String MANAGE = "payment.customer.manage";
    /** MOB-03: record a receipt only. Without MANAGE it is held to {@link CollectorScope} and to the person's own receipts. */
    public static final String COLLECT = "payment.collection.record";

    /** The document type of the number series (a code in the platform {@code document_type} list, V202612171500). */
    static final String DOC_TYPE = "RCT";
    static final int REFERENCE_MAX = 200;
    static final int CHEQUE_NO_MAX = 40;
    static final int CHEQUE_BANK_MAX = 100;
    static final int REASON_MAX = 200;
    static final int MIN_SEARCH = 2;
    /** Business day = India (no per-tenant time zone setting yet), as the other "today" rules. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final CustomerReceiptStore store;
    private final SupplierPaymentProperties properties;
    private final CustomerTerms customers;
    private final CustomerOpenInvoices openInvoices;
    private final PaymentModeLookup modes;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final CollectorScope collectors;
    private final CompanyDirectory companies;

    CustomerReceiptService(CustomerReceiptStore store, SupplierPaymentProperties properties, CustomerTerms customers,
            CustomerOpenInvoices openInvoices, PaymentModeLookup modes, BranchDirectory branches, FinancialYearLookup years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, AuditPeople people, Clock clock,
            org.springframework.context.ApplicationEventPublisher events, CollectorScope collectors, CompanyDirectory companies) {
        this.store = store;
        this.properties = properties;
        this.customers = customers;
        this.openInvoices = openInvoices;
        this.modes = modes;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
        this.events = events;
        this.collectors = collectors;
        this.companies = companies;
    }

    // ------------------------------------------------------------------ views

    @Schema(name = "CustomerReceiptMode")
    public record ModeOption(String code, String name, boolean cheque) {
    }

    @Schema(name = "CustomerReceiptBranch")
    public record BranchOption(UUID id, String name, boolean headOffice) {
    }

    @Schema(name = "CustomerReceiptLimits")
    public record Limits(int maxFutureDays, int maxPdcDays, int maxAllocations, int referenceMax, int chequeNoMax,
            int chequeBankMax, int reasonMax) {
    }

    /** {@code chequeModesConfigured} false = the master marks no cheque mode, so cheque details are optional for every mode. */
    @Schema(name = "CustomerReceiptOptions")
    public record Options(List<ModeOption> modes, boolean chequeModesConfigured, List<BranchOption> branches,
            Limits limits, LocalDate today, boolean countPdcBeforeClearance, String businessName) {
    }

    @Schema(name = "CustomerReceiptSummaryRow")
    public record ReceiptSummary(UUID id, String docNo, UUID branchId, String branchName, UUID customerId,
            String customerName, LocalDate receiptDate, String amount, String allocated, String onAccount,
            String modeCode, String modeLabel, String reference, String chequeNo, LocalDate chequeDate,
            String chequeBank, boolean pdc, boolean pendingClearance, CustomerReceiptStatus status, Instant clearedAt,
            Instant reversedAt, String reversalReason, Instant createdAt, long version) {
    }

    /** Tab counts and totals for the filter without its status. {@code paid} and {@code onAccount} leave reversed receipts out. */
    @Schema(name = "CustomerReceiptTotals")
    public record Totals(long all, long recorded, long cleared, long reversed, String paid, String onAccount,
            long pendingClearanceCount, String pendingClearanceAmount) {
    }

    @Schema(name = "CustomerReceiptPage")
    public record ReceiptPage(List<ReceiptSummary> items, Totals totals, int page, int size, long totalItems,
            int totalPages) {
    }

    @Schema(name = "CustomerReceiptAllocationRow")
    public record AllocationView(UUID invoiceId, String docNo, LocalDate docDate, String amount) {
    }

    @Schema(name = "CustomerReceiptDetail")
    public record ReceiptView(UUID id, String docNo, UUID branchId, String branchName, UUID customerId,
            String customerName, LocalDate receiptDate, String amount, String allocated, String onAccount,
            String modeCode, String modeLabel, String reference, String chequeNo, LocalDate chequeDate,
            String chequeBank, boolean pdc, boolean pendingClearance, CustomerReceiptStatus status, Instant clearedAt,
            Instant reversedAt, String reversalReason, UUID createdBy, String createdByName, Instant createdAt,
            List<AllocationView> allocations, Instant updatedAt, long version) {
    }

    /** What was written, and whether it was a replay of an earlier request with the same Idempotency-Key. */
    public record Created(ReceiptView payment, boolean replayed) {
    }

    public record NewReceiptRequest(UUID customerId, UUID branchId, LocalDate receiptDate, String amount,
            String modeCode, String reference, String chequeNo, LocalDate chequeDate, String chequeBank,
            List<NewAllocation> allocations) {
    }

    public record NewAllocation(UUID invoiceId, String amount) {
    }

    // ------------------------------------------------------------------ read

    @Schema(name = "CollectionCustomer", description = "A customer the signed-in field collector may take money from")
    public record CollectionCustomer(UUID id, String name, String phone, String route) {
    }

    @Schema(name = "CollectionInvoice", description = "An open posted invoice; money is text with 4 decimals")
    public record CollectionInvoice(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate, LocalDate dueDate, String open) {
    }

    /** MOB-03: the collector's own customers. Empty for a login that is nobody's salesman (office staff search instead). */
    @Transactional(readOnly = true)
    public List<CollectionCustomer> collectionCustomers() {
        requireCollector();
        return collectors.of(TenantContext.requireTenantId(), userId()).customers().stream()
                .map(c -> new CollectionCustomer(c.id(), c.name(), c.phone(), c.route())).toList();
    }

    /** MOB-03: what a customer still owes at one branch, oldest due first, from the same maths as the allocation check. */
    @Transactional(readOnly = true)
    public List<CollectionInvoice> collectionInvoices(UUID customerId, UUID branchId) {
        requireCollector();
        UUID tenantId = TenantContext.requireTenantId();
        if (scoped()) {
            CollectorScope.Scope scope = collectors.of(tenantId, userId());
            requireInScope(scope, customerId, branchId);
        } else if (customers.find(tenantId, customerId).isEmpty()) {
            throw customerNotFound();
        }
        return openInvoices.openInvoices(tenantId, customerId).stream().filter(o -> o.branchId().equals(branchId))
                .map(o -> new CollectionInvoice(o.invoiceId(), o.branchId(), o.docNo(), o.docDate(), o.dueDate(), money(o.open())))
                .toList();
    }

    @Transactional(readOnly = true)
    public Options options() {
        requireReader();
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> cheque = Set.copyOf(properties.chequeModeCodes());
        List<ModeOption> modeOptions = modes.activeModes(tenantId).stream()
                .map(m -> new ModeOption(m.code(), m.name(), cheque.contains(m.code()))).toList();
        CollectorScope.Scope scope = scoped() ? collectors.of(tenantId, userId()) : null;
        List<BranchOption> branchOptions = branches.branches(tenantId).stream()
                .filter(b -> scope == null || scope.branchIds().contains(b.id()))
                .map(b -> new BranchOption(b.id(), b.name(), b.headOffice())).toList();
        String business = companies.registrations().stream().findFirst()
                .map(c -> c.tradeName() == null || c.tradeName().isBlank() ? c.legalName() : c.tradeName()).orElse(null);
        return new Options(modeOptions, !cheque.isEmpty(), branchOptions,
                new Limits(properties.maxFutureDays(), properties.maxPdcDays(), properties.maxAllocations(),
                        REFERENCE_MAX, CHEQUE_NO_MAX, CHEQUE_BANK_MAX, REASON_MAX),
                today(), properties.countPdcBeforeClearance(), business);
    }

    @Transactional(readOnly = true)
    public ReceiptPage list(UUID customerId, CustomerReceiptStatus status, LocalDate from, LocalDate to, String q,
            int page, int size) {
        requireReader();
        UUID tenantId = TenantContext.requireTenantId();
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RECEIPT_DATE_RANGE_INVALID",
                    "The 'from' date must not be after the 'to' date.");
        }
        String search = search(q);
        Filter filter = new Filter(customerId, status == null ? null : status.name(), from, to, search, scoped() ? userId() : null);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        CustomerReceiptStore.Page rows = store.page(tenantId, filter, (int) Math.min(offset, Integer.MAX_VALUE), size);
        CustomerReceiptStore.Summary s = store.summary(tenantId, filter);
        Map<UUID, String> names = new java.util.HashMap<>();
        rows.rows().stream().map(Header::customerId).distinct()
                .forEach(id -> customers.find(tenantId, id).ifPresent(c -> names.put(id, c.name())));
        Totals totals = new Totals(s.recorded() + s.cleared() + s.reversed(), s.recorded(), s.cleared(), s.reversed(),
                money(s.paid()), money(s.onAccount()), s.pendingCount(), money(s.pendingAmount()));
        return new ReceiptPage(rows.rows().stream().map(h -> summary(h, names.get(h.customerId()))).toList(), totals,
                page, size, rows.total(), (int) ((rows.total() + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public ReceiptView get(UUID id) {
        requireReader();
        UUID tenantId = TenantContext.requireTenantId();
        Header h = store.find(tenantId, id, false).orElseThrow(CustomerReceiptService::notFound);
        if (scoped() && !h.createdBy().equals(userId())) {
            throw notFound();
        }
        return view(tenantId, h);
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public Created create(NewReceiptRequest cmd, String idempotencyKey) {
        boolean scoped = scoped();
        if (!scoped) {
            permissions.require(MANAGE);
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));

        // Shape checks that need no data first, so a bad request is refused the same way every time.
        Parsed in = parse(cmd);
        String requestHash = in.hash();

        if (idempotencyKey != null) {
            store.lockKey(tenantId, userId, idempotencyKey);
            Optional<Header> earlier = store.findByKey(tenantId, userId, idempotencyKey);
            if (earlier.isPresent()) {
                if (!requestHash.equals(earlier.get().requestHash())) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                            "This Idempotency-Key was already used for a different payment.");
                }
                return new Created(view(tenantId, earlier.get()), true); // the original, never a second payment
            }
        }

        CollectorScope.Scope scope = scoped ? collectors.of(tenantId, userId) : null;
        if (scope != null) {
            requireInScope(scope, in.customerId(), in.branchId());
            if (in.receiptDate().isBefore(scope.earliestDate())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_DATE_INVALID",
                        "A collection can be dated " + scope.earliestDate() + " or later. Ask the office to enter an older one.")
                        .setProperty("field", "receiptDate");
            }
        }

        CustomerTerms.Terms customer = customers.find(tenantId, in.customerId()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "RECEIPT_SUPPLIER_NOT_FOUND", "This customer doesn't exist."));
        BranchSummary branch = branches.branches(tenantId).stream().filter(b -> b.id().equals(in.branchId()))
                .findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "RECEIPT_BRANCH_NOT_FOUND",
                        "This branch doesn't exist."));
        LocalDate today = today();
        if (in.receiptDate().isAfter(today.plusDays(properties.maxFutureDays()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_DATE_INVALID",
                    properties.maxFutureDays() == 0 ? "The receipt date can't be in the future."
                            : "The receipt date can be at most " + properties.maxFutureDays() + " days ahead.")
                    .setProperty("field", "receiptDate");
        }
        ModeRef mode = modes.activeMode(tenantId, in.modeCode()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_MODE_UNKNOWN", "Choose a receipt mode from the list.")
                .setProperty("field", "modeCode"));
        checkCheque(in, mode);

        // One writer per customer from here, so two receipts cannot both fill the same bill.
        store.lockCustomer(tenantId, in.customerId());
        List<Allocation> allocated = checkAllocations(tenantId, in.customerId(), branch.id(), in);

        var fy = years.forBranchOn(branch.id(), in.receiptDate()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_NO_FINANCIAL_YEAR",
                "There is no financial year for the receipt date. Ask the owner to set up the books."));
        // Same transaction as the insert below: a failed payment gives its number back (no gaps).
        String docNo = numbers.next(branch.id(), DOC_TYPE, fy.id(), null).number();
        Instant now = clock.instant();
        UUID id = Uuids.v7();
        store.insert(tenantId, new NewReceipt(id, branch.id(), fy.id(), docNo, in.customerId(), in.receiptDate(),
                in.amount(), mode.code(), mode.name(), in.reference(), in.chequeNo(), in.chequeDate(), in.chequeBank(),
                idempotencyKey, idempotencyKey == null ? null : requestHash), userId, now);
        for (Allocation a : allocated) {
            store.insertAllocation(tenantId, id, a, userId, now);
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("status", CustomerReceiptStatus.RECORDED.name());
        after.put("customerId", in.customerId());
        after.put("branchId", branch.id());
        after.put("receiptDate", in.receiptDate().toString());
        after.put("amount", in.amount().toPlainString());
        after.put("mode", mode.code());
        after.put("allocations", in.allocations().stream()
                .map(a -> Map.of("invoiceId", a.invoiceId(), "amount", a.amount().toPlainString())).toList());
        if (in.chequeNo() != null) {
            after.put("chequeDate", in.chequeDate().toString()); // the cheque number and bank are not audited
            after.put("postDated", PaymentRules.isPdc(in.chequeDate(), in.receiptDate()));
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_RECEIPT, id,
                "Recorded receipt " + docNo + " of " + in.amount().toPlainString() + " to " + customer.name())
                .after(after));
        events.publishEvent(new com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptRecorded(tenantId, branch.id(), id,
                docNo, in.receiptDate(), in.customerId(), customer.name(), in.amount(), mode.code()));
        return new Created(view(tenantId, store.find(tenantId, id, false).orElseThrow(CustomerReceiptService::notFound)),
                false);
    }

    // ------------------------------------------------------------------ clear and reverse

    /** A cheque the bank has paid. Only a RECORDED payment that has cheque details. */
    @Transactional
    public ReceiptView clear(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        Header h = lock(tenantId, id, version);
        if (!CustomerReceiptStatus.RECORDED.name().equals(h.status()) || h.chequeNo() == null) {
            throw state(h.chequeNo() == null ? "Only a receipt made by cheque can be marked cleared."
                    : "Only a recorded cheque can be marked cleared.");
        }
        store.markCleared(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CLEAR, AuditEntity.CUSTOMER_RECEIPT, id,
                "Marked the cheque of payment " + h.docNo() + " as cleared")
                .before(Map.of("status", h.status())).after(Map.of("status", CustomerReceiptStatus.CLEARED.name())));
        return view(tenantId, store.find(tenantId, id, false).orElseThrow(CustomerReceiptService::notFound));
    }

    /** Final: the payment stops counting on the customer pages. To correct it, record a new one. */
    @Transactional
    public ReceiptView reverse(UUID id, long version, String reasonText) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        String reason = PaymentRules.tidy(reasonText);
        if (reason == null || reason.length() > REASON_MAX || PaymentRules.hasControl(reason)) {
            throw validation(List.of(fieldError("reason", "SIZE", "Write a reason of up to " + REASON_MAX
                    + " characters.")));
        }
        Header h = lock(tenantId, id, version);
        if (CustomerReceiptStatus.REVERSED.name().equals(h.status())) {
            throw state("This receipt has already been reversed.");
        }
        store.lockCustomer(tenantId, h.customerId());
        store.markReversed(tenantId, id, reason, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.CUSTOMER_RECEIPT, id,
                "Reversed receipt " + h.docNo() + " of " + h.amount().toPlainString())
                .before(Map.of("status", h.status()))
                .after(Map.of("status", CustomerReceiptStatus.REVERSED.name(), "reason", reason)));
        events.publishEvent(new com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptReversed(tenantId, h.branchId(), id,
                h.docNo(), today()));
        return view(tenantId, store.find(tenantId, id, false).orElseThrow(CustomerReceiptService::notFound));
    }

    // ------------------------------------------------------------------ open invoices

    /** Every line must be an open posted invoice of this customer and branch, with at least that much still open. */
    private List<Allocation> checkAllocations(UUID tenantId, UUID customerId, UUID branchId, Parsed in) {
        if (in.allocations().isEmpty()) {
            return List.of();
        }
        Map<UUID, Open> open = openInvoices.openInvoices(tenantId, customerId).stream()
                .collect(Collectors.toMap(Open::invoiceId, o -> o));
        List<Allocation> out = new ArrayList<>();
        for (int i = 0; i < in.allocations().size(); i++) {
            Allocation a = in.allocations().get(i);
            Open ref = open.get(a.invoiceId());
            String field = "allocations[" + i + "].amount";
            // Another tenant's, another customer's, a draft, cancelled or settled invoice are all the same refusal.
            if (ref == null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_INVOICE_INVALID",
                        "Allocate only to open invoices of this customer.").setProperty("field", field);
            }
            if (!branchId.equals(ref.branchId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_INVOICE_BRANCH_MISMATCH",
                        "Invoice " + ref.docNo() + " belongs to another branch than this payment.")
                        .setProperty("field", field);
            }
            if (a.amount().compareTo(ref.open()) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_ALLOCATION_EXCEEDS_OPEN",
                        "Invoice " + ref.docNo() + " has only " + money(ref.open()) + " still open.")
                        .setProperty("field", field).setProperty("invoiceId", ref.invoiceId())
                        .setProperty("open", money(ref.open()));
            }
            out.add(new Allocation(a.invoiceId(), a.amount(), ref.docNo(), ref.docDate()));
        }
        return out;
    }

    // ------------------------------------------------------------------ parsing and rules

    /** The request after shape checks: exact money, tidy text, no duplicate bill, allocations within the amount. */
    private record Parsed(UUID customerId, UUID branchId, LocalDate receiptDate, BigDecimal amount, String modeCode,
            String reference, String chequeNo, LocalDate chequeDate, String chequeBank, List<Allocation> allocations) {

        String hash() {
            List<String> parts = new ArrayList<>(List.of(customerId.toString(), branchId.toString(),
                    receiptDate.toString(), amount.toPlainString(), modeCode, String.valueOf(reference),
                    String.valueOf(chequeNo), String.valueOf(chequeDate), String.valueOf(chequeBank)));
            allocations.stream().sorted(Comparator.comparing(Allocation::invoiceId))
                    .forEach(a -> parts.add(a.invoiceId() + ":" + a.amount().toPlainString()));
            return PaymentRules.requestHash(parts);
        }
    }

    private Parsed parse(NewReceiptRequest cmd) {
        List<Map<String, String>> errors = new ArrayList<>();
        BigDecimal amount = PaymentRules.positiveMoney(cmd.amount()).orElse(null);
        if (amount == null) {
            errors.add(fieldError("amount", "PATTERN", "Enter an amount above 0, with up to 4 decimals."));
        }
        String reference = PaymentRules.tidy(cmd.reference());
        if (reference != null && (reference.length() > REFERENCE_MAX || PaymentRules.hasControl(reference))) {
            errors.add(fieldError("reference", "SIZE", "Keep the reference under " + REFERENCE_MAX + " characters."));
        }
        String chequeNo = PaymentRules.tidy(cmd.chequeNo());
        String chequeBank = PaymentRules.tidy(cmd.chequeBank());
        if (chequeNo != null && (chequeNo.length() > CHEQUE_NO_MAX || PaymentRules.hasControl(chequeNo))) {
            errors.add(fieldError("chequeNo", "SIZE", "Keep the cheque number under " + CHEQUE_NO_MAX + " characters."));
        }
        if (chequeBank != null && (chequeBank.length() > CHEQUE_BANK_MAX || PaymentRules.hasControl(chequeBank))) {
            errors.add(fieldError("chequeBank", "SIZE", "Keep the bank name under " + CHEQUE_BANK_MAX + " characters."));
        }
        List<Allocation> allocations = new ArrayList<>();
        List<NewAllocation> given = cmd.allocations() == null ? List.of() : cmd.allocations();
        if (given.size() > properties.maxAllocations()) {
            errors.add(fieldError("allocations", "SIZE", "Allocate to at most " + properties.maxAllocations()
                    + " invoices in one payment."));
        } else {
            Set<UUID> seen = new HashSet<>();
            BigDecimal total = BigDecimal.ZERO;
            for (int i = 0; i < given.size(); i++) {
                NewAllocation a = given.get(i);
                Optional<BigDecimal> v = PaymentRules.positiveMoney(a.amount());
                if (a.invoiceId() == null) {
                    errors.add(fieldError("allocations[" + i + "].invoiceId", "NOT_NULL", "Choose the invoice."));
                } else if (v.isEmpty()) {
                    errors.add(fieldError("allocations[" + i + "].amount", "PATTERN",
                            "Enter an amount above 0, with up to 4 decimals."));
                } else if (!seen.add(a.invoiceId())) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_DUPLICATE_INVOICE",
                            "Each invoice can appear on one line only.");
                } else {
                    allocations.add(new Allocation(a.invoiceId(), v.get(), null, null));
                    total = total.add(v.get());
                }
            }
            if (amount != null && errors.isEmpty() && total.compareTo(amount) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_OVER_ALLOCATED",
                        "The invoices add up to " + money(total) + ", more than the receipt of " + money(amount) + ".")
                        .setProperty("allocated", money(total)).setProperty("amount", money(amount));
            }
        }
        if (!errors.isEmpty()) {
            throw validation(errors);
        }
        return new Parsed(cmd.customerId(), cmd.branchId(), cmd.receiptDate(), amount, cmd.modeCode(), reference,
                chequeNo, cmd.chequeDate(), chequeBank, allocations);
    }

    /** Cheque details are all or none, and required exactly for the configured cheque modes. */
    private void checkCheque(Parsed in, ModeRef mode) {
        boolean any = in.chequeNo() != null || in.chequeDate() != null || in.chequeBank() != null;
        boolean all = in.chequeNo() != null && in.chequeDate() != null && in.chequeBank() != null;
        boolean chequeMode = properties.chequeModeCodes().contains(mode.code());
        if (any && !all) {
            throw cheque("Enter the cheque number, date and bank together, or leave them all empty.");
        }
        if (chequeMode && !all) {
            throw cheque("Enter the cheque number, date and bank for " + mode.name() + ".");
        }
        if (any && !properties.chequeModeCodes().isEmpty() && !chequeMode) {
            throw cheque("Cheque details belong to a cheque payment, not " + mode.name() + ".");
        }
        if (all && in.chequeDate().isAfter(in.receiptDate().plusDays(properties.maxPdcDays()))) {
            throw cheque("A cheque can be dated at most " + properties.maxPdcDays() + " days after the payment.");
        }
    }

    // ------------------------------------------------------------------ helpers

    private Header lock(UUID tenantId, UUID id, long version) {
        Header h = store.find(tenantId, id, true).orElseThrow(CustomerReceiptService::notFound);
        if (h.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return h;
    }

    private static MarunthagamException state(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "RECEIPT_STATE_INVALID", message);
    }

    private static MarunthagamException cheque(String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RECEIPT_CHEQUE_INVALID", message)
                .setProperty("field", "chequeNo");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RECEIPT_NOT_FOUND", "This receipt doesn't exist.");
    }

    private static Map<String, String> fieldError(String field, String code, String message) {
        return Map.of("field", field, "code", code, "message", message);
    }

    /** The same Problem Details shape as Bean Validation failures: COMMON_VALIDATION_FAILED with errors[]. */
    private static MarunthagamException validation(List<Map<String, String>> errors) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                "Some request values are not valid.").setProperty("errors", errors);
    }

    private void requireAny() {
        if (!permissions.has(VIEW) && !permissions.has(MANAGE)) {
            permissions.require(VIEW); // answers 403 COMMON_PERMISSION_DENIED
        }
    }

    /** A field collector: may record, but is not office staff who manage receipts. */
    private boolean scoped() {
        return !permissions.has(MANAGE) && permissions.has(COLLECT);
    }

    private void requireReader() {
        if (!permissions.has(COLLECT)) {
            requireAny();
        }
    }

    private void requireCollector() {
        if (!permissions.has(MANAGE)) {
            permissions.require(COLLECT);
        }
    }

    private static UUID userId() {
        return TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
    }

    private static void requireInScope(CollectorScope.Scope scope, UUID customerId, UUID branchId) {
        if (scope.customers().stream().noneMatch(c -> c.id().equals(customerId))) {
            throw customerNotFound();
        }
        if (!scope.branchIds().contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RECEIPT_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    private static MarunthagamException customerNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RECEIPT_SUPPLIER_NOT_FOUND", "This customer doesn't exist.");
    }

    private static String search(String q) {
        String search = PaymentRules.tidy(q);
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RECEIPT_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static String money(BigDecimal v) {
        return SupplierLedgerMaths.money(v).toPlainString();
    }

    private static boolean pending(Header h) {
        return CustomerReceiptStatus.RECORDED.name().equals(h.status()) && h.pdc();
    }

    private ReceiptSummary summary(Header h, String customerName) {
        return new ReceiptSummary(h.id(), h.docNo(), h.branchId(), h.branchName(), h.customerId(), customerName,
                h.receiptDate(), money(h.amount()), money(h.allocated()), money(h.amount().subtract(h.allocated())),
                h.modeCode(), h.modeLabel(), h.reference(), h.chequeNo(), h.chequeDate(), h.chequeBank(), h.pdc(),
                pending(h), CustomerReceiptStatus.valueOf(h.status()), h.clearedAt(), h.reversedAt(),
                h.reversalReason(), h.createdAt(), h.version());
    }

    private ReceiptView view(UUID tenantId, Header h) {
        Map<UUID, String> names = people.names(tenantId);
        List<Allocation> allocations = store.allocations(tenantId, h.id());
        List<AllocationView> lines = allocations.stream()
                .map(a -> new AllocationView(a.invoiceId(), a.docNo(), a.docDate(), money(a.amount()))).toList();
        String customerName = customers.find(tenantId, h.customerId()).map(CustomerTerms.Terms::name).orElse(null);
        return new ReceiptView(h.id(), h.docNo(), h.branchId(), h.branchName(), h.customerId(), customerName,
                h.receiptDate(), money(h.amount()), money(h.allocated()), money(h.amount().subtract(h.allocated())),
                h.modeCode(), h.modeLabel(), h.reference(), h.chequeNo(), h.chequeDate(), h.chequeBank(), h.pdc(),
                pending(h), CustomerReceiptStatus.valueOf(h.status()), h.clearedAt(), h.reversedAt(),
                h.reversalReason(), h.createdBy(), names.get(h.createdBy()), h.createdAt(), lines, h.updatedAt(),
                h.version());
    }
}
