package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.OpenItem;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.PaymentFact;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierPaymentStatus;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentStore;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentStore.Allocation;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentStore.Filter;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentStore.Header;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentStore.NewPayment;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource.InvoiceRef;
import com.setupsworks.marunthagam.modules.returns.api.DebitNoteLedgerSource;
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
 * Supplier payments (/finance/payments, ACC-02): money paid to a supplier, optionally allocated to posted purchase
 * invoices, the rest on account. A recorded payment is never edited or deleted (a database trigger too): a cheque is
 * marked CLEARED when the bank pays it, and a wrong payment is REVERSED (final) and recorded again.
 *
 * <p>The open amount of a bill is read from {@link SupplierLedgerMaths}, the same maths as the Supplier outstanding
 * page: payments allocated to a bill come off it first, then debit notes and payments on account clear the oldest
 * bills. An allocation can never exceed what that maths says is open. All writes of one supplier run under one
 * advisory lock, inside one transaction with the audit entry.
 *
 * <p>Rules chosen by the builder, NOT confirmed (Prakalya to confirm; Nitheesh owns this money module and must review):
 * manage = record, clear and reverse (one permission); the amount and each allocation are positive text with at most 4
 * decimals; an invoice must be a POSTED invoice of the same supplier AND the same branch as the payment; a payment may
 * be dated up to {@code meno.payment.max-future-days} after today; cheque details (number, date, bank) are all or none
 * and are required exactly for the modes in {@code meno.payment.cheque-mode-codes} (empty list = optional for every
 * mode); a cheque dated after the payment is a post-dated cheque (PDC); an inactive supplier can still be paid; the
 * number comes from the branch's "PAY" series for the financial year of the payment date (409
 * TENANCY_NUMBER_SERIES_MISSING until it is set up). Nothing is posted to accounting yet (no vouchers exist), and the
 * PaymentRecorded / PaymentReversed events are not published.
 */
@Service
public class SupplierPaymentService {

    public static final String VIEW = "payment.supplier.view";
    public static final String MANAGE = "payment.supplier.manage";

    /** The document type of the number series (a code in the platform {@code document_type} list, V202612171500). */
    static final String DOC_TYPE = "PAY";
    static final int REFERENCE_MAX = 200;
    static final int CHEQUE_NO_MAX = 40;
    static final int CHEQUE_BANK_MAX = 100;
    static final int REASON_MAX = 200;
    static final int MIN_SEARCH = 2;
    /** Business day = India (no per-tenant time zone setting yet), as the other "today" rules. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final SupplierPaymentStore store;
    private final SupplierPaymentProperties properties;
    private final SupplierLookup suppliers;
    private final SupplierTerms terms;
    private final PurchaseLedgerSource invoices;
    private final DebitNoteLedgerSource debitNotes;
    private final PaymentModeLookup modes;
    private final BranchDirectory branches;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;

    SupplierPaymentService(SupplierPaymentStore store, SupplierPaymentProperties properties, SupplierLookup suppliers,
            SupplierTerms terms, PurchaseLedgerSource invoices, DebitNoteLedgerSource debitNotes,
            PaymentModeLookup modes, BranchDirectory branches, FinancialYearLookup years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, AuditPeople people, Clock clock,
            org.springframework.context.ApplicationEventPublisher events) {
        this.store = store;
        this.properties = properties;
        this.suppliers = suppliers;
        this.terms = terms;
        this.invoices = invoices;
        this.debitNotes = debitNotes;
        this.modes = modes;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
        this.events = events;
    }

    // ------------------------------------------------------------------ views

    @Schema(name = "SupplierPaymentMode")
    public record ModeOption(String code, String name, boolean cheque) {
    }

    @Schema(name = "SupplierPaymentBranch")
    public record BranchOption(UUID id, String name, boolean headOffice) {
    }

    @Schema(name = "SupplierPaymentLimits")
    public record Limits(int maxFutureDays, int maxPdcDays, int maxAllocations, int referenceMax, int chequeNoMax,
            int chequeBankMax, int reasonMax) {
    }

    /** {@code chequeModesConfigured} false = the master marks no cheque mode, so cheque details are optional for every mode. */
    @Schema(name = "SupplierPaymentOptions")
    public record Options(List<ModeOption> modes, boolean chequeModesConfigured, List<BranchOption> branches,
            Limits limits, LocalDate today, boolean countPdcBeforeClearance) {
    }

    @Schema(name = "SupplierPaymentSummaryRow")
    public record PaymentSummary(UUID id, String docNo, UUID branchId, String branchName, UUID supplierId,
            String supplierName, LocalDate paymentDate, String amount, String allocated, String onAccount,
            String modeCode, String modeLabel, String reference, String chequeNo, LocalDate chequeDate,
            String chequeBank, boolean pdc, boolean pendingClearance, SupplierPaymentStatus status, Instant clearedAt,
            Instant reversedAt, String reversalReason, Instant createdAt, long version) {
    }

    /** Tab counts and totals for the filter without its status. {@code paid} and {@code onAccount} leave reversed payments out. */
    @Schema(name = "SupplierPaymentTotals")
    public record Totals(long all, long recorded, long cleared, long reversed, String paid, String onAccount,
            long pendingClearanceCount, String pendingClearanceAmount) {
    }

    @Schema(name = "SupplierPaymentPage")
    public record PaymentPage(List<PaymentSummary> items, Totals totals, int page, int size, long totalItems,
            int totalPages) {
    }

    @Schema(name = "SupplierPaymentAllocationRow")
    public record AllocationView(UUID invoiceId, String docNo, LocalDate docDate, String amount) {
    }

    @Schema(name = "SupplierPaymentDetail")
    public record PaymentView(UUID id, String docNo, UUID branchId, String branchName, UUID supplierId,
            String supplierName, LocalDate paymentDate, String amount, String allocated, String onAccount,
            String modeCode, String modeLabel, String reference, String chequeNo, LocalDate chequeDate,
            String chequeBank, boolean pdc, boolean pendingClearance, SupplierPaymentStatus status, Instant clearedAt,
            Instant reversedAt, String reversalReason, UUID createdBy, String createdByName, Instant createdAt,
            List<AllocationView> allocations, Instant updatedAt, long version) {
    }

    /** What was written, and whether it was a replay of an earlier request with the same Idempotency-Key. */
    public record Created(PaymentView payment, boolean replayed) {
    }

    public record NewPaymentRequest(UUID supplierId, UUID branchId, LocalDate paymentDate, String amount,
            String modeCode, String reference, String chequeNo, LocalDate chequeDate, String chequeBank,
            List<NewAllocation> allocations) {
    }

    public record NewAllocation(UUID invoiceId, String amount) {
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public Options options() {
        requireAny();
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> cheque = Set.copyOf(properties.chequeModeCodes());
        List<ModeOption> modeOptions = modes.activeModes(tenantId).stream()
                .map(m -> new ModeOption(m.code(), m.name(), cheque.contains(m.code()))).toList();
        List<BranchOption> branchOptions = branches.branches(tenantId).stream()
                .map(b -> new BranchOption(b.id(), b.name(), b.headOffice())).toList();
        return new Options(modeOptions, !cheque.isEmpty(), branchOptions,
                new Limits(properties.maxFutureDays(), properties.maxPdcDays(), properties.maxAllocations(),
                        REFERENCE_MAX, CHEQUE_NO_MAX, CHEQUE_BANK_MAX, REASON_MAX),
                today(), properties.countPdcBeforeClearance());
    }

    @Transactional(readOnly = true)
    public PaymentPage list(UUID supplierId, SupplierPaymentStatus status, LocalDate from, LocalDate to, String q,
            int page, int size) {
        requireAny();
        UUID tenantId = TenantContext.requireTenantId();
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_DATE_RANGE_INVALID",
                    "The 'from' date must not be after the 'to' date.");
        }
        String search = search(q);
        Filter filter = new Filter(supplierId, status == null ? null : status.name(), from, to, search);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        SupplierPaymentStore.Page rows = store.page(tenantId, filter, (int) Math.min(offset, Integer.MAX_VALUE), size);
        SupplierPaymentStore.Summary s = store.summary(tenantId, filter);
        Map<UUID, String> names = suppliers.names(tenantId,
                rows.rows().stream().map(Header::supplierId).collect(Collectors.toSet()));
        Totals totals = new Totals(s.recorded() + s.cleared() + s.reversed(), s.recorded(), s.cleared(), s.reversed(),
                money(s.paid()), money(s.onAccount()), s.pendingCount(), money(s.pendingAmount()));
        return new PaymentPage(rows.rows().stream().map(h -> summary(h, names.get(h.supplierId()))).toList(), totals,
                page, size, rows.total(), (int) ((rows.total() + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public PaymentView get(UUID id) {
        requireAny();
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, store.find(tenantId, id, false).orElseThrow(SupplierPaymentService::notFound));
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public Created create(NewPaymentRequest cmd, String idempotencyKey) {
        permissions.require(MANAGE);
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

        SupplierRef supplier = suppliers.find(tenantId, in.supplierId()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PAYMENT_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        BranchSummary branch = branches.branches(tenantId).stream().filter(b -> b.id().equals(in.branchId()))
                .findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PAYMENT_BRANCH_NOT_FOUND",
                        "This branch doesn't exist."));
        LocalDate today = today();
        if (in.paymentDate().isAfter(today.plusDays(properties.maxFutureDays()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_DATE_INVALID",
                    properties.maxFutureDays() == 0 ? "The payment date can't be in the future."
                            : "The payment date can be at most " + properties.maxFutureDays() + " days ahead.")
                    .setProperty("field", "paymentDate");
        }
        ModeRef mode = modes.activeMode(tenantId, in.modeCode()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_MODE_UNKNOWN", "Choose a payment mode from the list.")
                .setProperty("field", "modeCode"));
        checkCheque(in, mode);

        // One writer per supplier from here, so two payments cannot both fill the same bill.
        store.lockSupplier(tenantId, supplier.id());
        checkAllocations(tenantId, supplier.id(), branch.id(), in);

        var fy = years.forBranchOn(branch.id(), in.paymentDate()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_NO_FINANCIAL_YEAR",
                "There is no financial year for the payment date. Ask the owner to set up the books."));
        // Same transaction as the insert below: a failed payment gives its number back (no gaps).
        String docNo = numbers.next(branch.id(), DOC_TYPE, fy.id(), null).number();
        Instant now = clock.instant();
        UUID id = Uuids.v7();
        store.insert(tenantId, new NewPayment(id, branch.id(), fy.id(), docNo, supplier.id(), in.paymentDate(),
                in.amount(), mode.code(), mode.name(), in.reference(), in.chequeNo(), in.chequeDate(), in.chequeBank(),
                idempotencyKey, idempotencyKey == null ? null : requestHash), userId, now);
        for (Allocation a : in.allocations()) {
            store.insertAllocation(tenantId, id, a.invoiceId(), a.amount(), userId, now);
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("status", SupplierPaymentStatus.RECORDED.name());
        after.put("supplierId", supplier.id());
        after.put("branchId", branch.id());
        after.put("paymentDate", in.paymentDate().toString());
        after.put("amount", in.amount().toPlainString());
        after.put("mode", mode.code());
        after.put("allocations", in.allocations().stream()
                .map(a -> Map.of("invoiceId", a.invoiceId(), "amount", a.amount().toPlainString())).toList());
        if (in.chequeNo() != null) {
            after.put("chequeDate", in.chequeDate().toString()); // the cheque number and bank are not audited
            after.put("postDated", PaymentRules.isPdc(in.chequeDate(), in.paymentDate()));
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPLIER_PAYMENT, id,
                "Recorded payment " + docNo + " of " + in.amount().toPlainString() + " to " + supplier.name())
                .after(after));
        events.publishEvent(new com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentRecorded(tenantId, branch.id(), id,
                docNo, in.paymentDate(), supplier.id(), in.amount(), mode.code()));
        return new Created(view(tenantId, store.find(tenantId, id, false).orElseThrow(SupplierPaymentService::notFound)),
                false);
    }

    // ------------------------------------------------------------------ clear and reverse

    /** A cheque the bank has paid. Only a RECORDED payment that has cheque details. */
    @Transactional
    public PaymentView clear(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        Header h = lock(tenantId, id, version);
        if (!SupplierPaymentStatus.RECORDED.name().equals(h.status()) || h.chequeNo() == null) {
            throw state(h.chequeNo() == null ? "Only a payment made by cheque can be marked cleared."
                    : "Only a recorded cheque can be marked cleared.");
        }
        store.markCleared(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CLEAR, AuditEntity.SUPPLIER_PAYMENT, id,
                "Marked the cheque of payment " + h.docNo() + " as cleared")
                .before(Map.of("status", h.status())).after(Map.of("status", SupplierPaymentStatus.CLEARED.name())));
        return view(tenantId, store.find(tenantId, id, false).orElseThrow(SupplierPaymentService::notFound));
    }

    /** Final: the payment stops counting on the supplier pages. To correct it, record a new one. */
    @Transactional
    public PaymentView reverse(UUID id, long version, String reasonText) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        String reason = PaymentRules.tidy(reasonText);
        if (reason == null || reason.length() > REASON_MAX || PaymentRules.hasControl(reason)) {
            throw validation(List.of(fieldError("reason", "SIZE", "Write a reason of up to " + REASON_MAX
                    + " characters.")));
        }
        Header h = lock(tenantId, id, version);
        if (SupplierPaymentStatus.REVERSED.name().equals(h.status())) {
            throw state("This payment has already been reversed.");
        }
        store.lockSupplier(tenantId, h.supplierId());
        store.markReversed(tenantId, id, reason, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.SUPPLIER_PAYMENT, id,
                "Reversed payment " + h.docNo() + " of " + h.amount().toPlainString())
                .before(Map.of("status", h.status()))
                .after(Map.of("status", SupplierPaymentStatus.REVERSED.name(), "reason", reason)));
        events.publishEvent(new com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentReversed(tenantId, h.branchId(), id,
                h.docNo(), today()));
        return view(tenantId, store.find(tenantId, id, false).orElseThrow(SupplierPaymentService::notFound));
    }

    // ------------------------------------------------------------------ open bills

    /**
     * What is still open on each posted bill of the supplier, by the SAME maths as the Supplier outstanding page:
     * payments allocated to a bill first, then debit notes and payments on account clear the oldest bills. Counts every
     * payment that is not reversed (a post-dated cheque too: it is already allocated).
     */
    Map<UUID, BigDecimal> openAmounts(UUID tenantId, UUID supplierId) {
        SupplierTerms.Terms t = terms.find(tenantId, supplierId).orElse(new SupplierTerms.Terms(null, null, null));
        List<Doc> docs = new ArrayList<>();
        invoices.postedInvoices(tenantId, supplierId).forEach(i -> docs.add(new Doc(DocType.PURCHASE_INVOICE, i.id(),
                i.docNo(), i.docDate(), i.branchId(), i.branchName(), i.amount())));
        debitNotes.postedDebitNotes(tenantId, supplierId).forEach(d -> docs.add(new Doc(DocType.DEBIT_NOTE, d.id(),
                d.docNo(), d.docDate(), d.branchId(), d.branchName(), d.amount())));
        Map<UUID, Map<UUID, BigDecimal>> allocations = store.allocationsOfSupplier(tenantId, supplierId);
        List<PaymentFact> facts = new ArrayList<>();
        for (Header p : store.notReversed(tenantId, supplierId, true)) {
            docs.add(new Doc(DocType.PAYMENT, p.id(), p.docNo(), p.paymentDate(), p.branchId(), p.branchName(),
                    p.amount()));
            facts.add(new PaymentFact(p.id(), p.amount(), allocations.getOrDefault(p.id(), Map.of())));
        }
        docs.sort(SupplierLedgerMaths.ORDER);
        Integer creditDays = t.creditDays();
        Function<Doc, LocalDate> due = d -> creditDays == null ? d.date() : d.date().plusDays(creditDays);
        SupplierLedgerMaths.Settlement settlement = SupplierLedgerMaths.settle(
                SupplierLedgerMaths.signedOpening(t.openingBalance(), t.openingSide()), docs, due,
                SupplierLedgerMaths.applied(docs, facts));
        Map<UUID, BigDecimal> open = new LinkedHashMap<>();
        for (OpenItem i : settlement.items()) {
            if (i.doc() != null) {
                open.put(i.doc().id(), i.open());
            }
        }
        return open;
    }

    private void checkAllocations(UUID tenantId, UUID supplierId, UUID branchId, Parsed in) {
        if (in.allocations().isEmpty()) {
            return;
        }
        Map<UUID, InvoiceRef> refs = invoices.invoices(tenantId, in.allocations().stream().map(Allocation::invoiceId)
                .toList()).stream().collect(Collectors.toMap(InvoiceRef::id, r -> r));
        Map<UUID, BigDecimal> open = openAmounts(tenantId, supplierId);
        for (int i = 0; i < in.allocations().size(); i++) {
            Allocation a = in.allocations().get(i);
            InvoiceRef ref = refs.get(a.invoiceId());
            String field = "allocations[" + i + "].amount";
            // Another tenant's, a draft, a reversed or another supplier's invoice are all the same refusal.
            if (ref == null || !supplierId.equals(ref.supplierId()) || !"POSTED".equals(ref.status())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_INVOICE_INVALID",
                        "Allocate only to posted bills of this supplier.").setProperty("field", field);
            }
            if (!branchId.equals(ref.branchId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_INVOICE_BRANCH_MISMATCH",
                        "Bill " + ref.docNo() + " belongs to another branch than this payment.")
                        .setProperty("field", field);
            }
            BigDecimal left = open.getOrDefault(ref.id(), BigDecimal.ZERO);
            if (a.amount().compareTo(left) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_ALLOCATION_EXCEEDS_OPEN",
                        "Bill " + ref.docNo() + " has only " + money(left) + " still open.")
                        .setProperty("field", field).setProperty("invoiceId", ref.id())
                        .setProperty("open", money(left));
            }
        }
    }

    // ------------------------------------------------------------------ parsing and rules

    /** The request after shape checks: exact money, tidy text, no duplicate bill, allocations within the amount. */
    private record Parsed(UUID supplierId, UUID branchId, LocalDate paymentDate, BigDecimal amount, String modeCode,
            String reference, String chequeNo, LocalDate chequeDate, String chequeBank, List<Allocation> allocations) {

        String hash() {
            List<String> parts = new ArrayList<>(List.of(supplierId.toString(), branchId.toString(),
                    paymentDate.toString(), amount.toPlainString(), modeCode, String.valueOf(reference),
                    String.valueOf(chequeNo), String.valueOf(chequeDate), String.valueOf(chequeBank)));
            allocations.stream().sorted(Comparator.comparing(Allocation::invoiceId))
                    .forEach(a -> parts.add(a.invoiceId() + ":" + a.amount().toPlainString()));
            return PaymentRules.requestHash(parts);
        }
    }

    private Parsed parse(NewPaymentRequest cmd) {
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
                    + " bills in one payment."));
        } else {
            Set<UUID> seen = new HashSet<>();
            BigDecimal total = BigDecimal.ZERO;
            for (int i = 0; i < given.size(); i++) {
                NewAllocation a = given.get(i);
                Optional<BigDecimal> v = PaymentRules.positiveMoney(a.amount());
                if (a.invoiceId() == null) {
                    errors.add(fieldError("allocations[" + i + "].invoiceId", "NOT_NULL", "Choose the bill."));
                } else if (v.isEmpty()) {
                    errors.add(fieldError("allocations[" + i + "].amount", "PATTERN",
                            "Enter an amount above 0, with up to 4 decimals."));
                } else if (!seen.add(a.invoiceId())) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_DUPLICATE_INVOICE",
                            "Each bill can appear on one line only.");
                } else {
                    allocations.add(new Allocation(a.invoiceId(), v.get()));
                    total = total.add(v.get());
                }
            }
            if (amount != null && errors.isEmpty() && total.compareTo(amount) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_OVER_ALLOCATED",
                        "The bills add up to " + money(total) + ", more than the payment of " + money(amount) + ".")
                        .setProperty("allocated", money(total)).setProperty("amount", money(amount));
            }
        }
        if (!errors.isEmpty()) {
            throw validation(errors);
        }
        return new Parsed(cmd.supplierId(), cmd.branchId(), cmd.paymentDate(), amount, cmd.modeCode(), reference,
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
        if (all && in.chequeDate().isAfter(in.paymentDate().plusDays(properties.maxPdcDays()))) {
            throw cheque("A cheque can be dated at most " + properties.maxPdcDays() + " days after the payment.");
        }
    }

    // ------------------------------------------------------------------ helpers

    private Header lock(UUID tenantId, UUID id, long version) {
        Header h = store.find(tenantId, id, true).orElseThrow(SupplierPaymentService::notFound);
        if (h.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return h;
    }

    private static MarunthagamException state(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_STATE_INVALID", message);
    }

    private static MarunthagamException cheque(String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_CHEQUE_INVALID", message)
                .setProperty("field", "chequeNo");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "This payment doesn't exist.");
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

    private static String search(String q) {
        String search = PaymentRules.tidy(q);
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_SEARCH_TOO_SHORT",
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
        return SupplierPaymentStatus.RECORDED.name().equals(h.status()) && h.pdc();
    }

    private PaymentSummary summary(Header h, String supplierName) {
        return new PaymentSummary(h.id(), h.docNo(), h.branchId(), h.branchName(), h.supplierId(), supplierName,
                h.paymentDate(), money(h.amount()), money(h.allocated()), money(h.amount().subtract(h.allocated())),
                h.modeCode(), h.modeLabel(), h.reference(), h.chequeNo(), h.chequeDate(), h.chequeBank(), h.pdc(),
                pending(h), SupplierPaymentStatus.valueOf(h.status()), h.clearedAt(), h.reversedAt(),
                h.reversalReason(), h.createdAt(), h.version());
    }

    private PaymentView view(UUID tenantId, Header h) {
        Map<UUID, String> names = people.names(tenantId);
        List<Allocation> allocations = store.allocations(tenantId, h.id());
        Map<UUID, InvoiceRef> refs = invoices.invoices(tenantId, allocations.stream().map(Allocation::invoiceId)
                .toList()).stream().collect(Collectors.toMap(InvoiceRef::id, r -> r));
        List<AllocationView> lines = allocations.stream().map(a -> {
            InvoiceRef r = refs.get(a.invoiceId());
            return new AllocationView(a.invoiceId(), r == null ? null : r.docNo(), r == null ? null : r.docDate(),
                    money(a.amount()));
        }).toList();
        String supplierName = suppliers.find(tenantId, h.supplierId()).map(SupplierRef::name).orElse(null);
        return new PaymentView(h.id(), h.docNo(), h.branchId(), h.branchName(), h.supplierId(), supplierName,
                h.paymentDate(), money(h.amount()), money(h.allocated()), money(h.amount().subtract(h.allocated())),
                h.modeCode(), h.modeLabel(), h.reference(), h.chequeNo(), h.chequeDate(), h.chequeBank(), h.pdc(),
                pending(h), SupplierPaymentStatus.valueOf(h.status()), h.clearedAt(), h.reversedAt(),
                h.reversalReason(), h.createdBy(), names.get(h.createdBy()), h.createdAt(), lines, h.updatedAt(),
                h.version());
    }
}
