package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentRecorded;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentReversed;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementDocument.Facts;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierPayment;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierPaymentAllocation;
import com.setupsworks.marunthagam.modules.payment.dto.request.RecordSupplierPaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.SettlementStatusFilter;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentPageResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.payment.mapper.SettlementMapper;
import com.setupsworks.marunthagam.modules.payment.repository.SettlementFilter;
import com.setupsworks.marunthagam.modules.payment.repository.SettlementRepository.Counted;
import com.setupsworks.marunthagam.modules.payment.repository.SettlementTotals;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentAllocationRepository;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierPaymentRepository;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Allocation;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Checked;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Kind;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Typed;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.TypedAllocation;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource.InvoiceRef;
import com.setupsworks.marunthagam.modules.returns.api.DebitNoteLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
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

    /** What was written, and whether it was a replay of an earlier request with the same Idempotency-Key. */
    public record Recorded(SupplierPaymentDetailResponse payment, boolean replayed) {
    }

    /** The document type of the number series (a code in the platform {@code document_type} list, V202612171500). */
    private static final String DOC_TYPE = "PAY";
    private static final Kind KIND = Kind.PAYMENT;

    private final SupplierPaymentRepository payments;
    private final SupplierPaymentAllocationRepository allocations;
    private final SettlementTotals totals;
    private final SettlementMapper mapper;
    private final SettlementForm form;
    private final SupplierPaymentProperties properties;
    private final SupplierLookup suppliers;
    private final SupplierTerms terms;
    private final PurchaseLedgerSource invoices;
    private final DebitNoteLedgerSource debitNotes;
    private final PaymentModeLookup modes;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    SupplierPaymentService(SupplierPaymentRepository payments, SupplierPaymentAllocationRepository allocations,
            SettlementTotals totals, SettlementMapper mapper, SettlementForm form,
            SupplierPaymentProperties properties, SupplierLookup suppliers, SupplierTerms terms,
            PurchaseLedgerSource invoices, DebitNoteLedgerSource debitNotes, PaymentModeLookup modes,
            BranchDirectory branches, NumberSeriesFacade numbers, AuditRecorder audit, AuditPeople people, Clock clock,
            ApplicationEventPublisher events) {
        this.payments = payments;
        this.allocations = allocations;
        this.totals = totals;
        this.mapper = mapper;
        this.form = form;
        this.properties = properties;
        this.suppliers = suppliers;
        this.terms = terms;
        this.invoices = invoices;
        this.debitNotes = debitNotes;
        this.modes = modes;
        this.branches = branches;
        this.numbers = numbers;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
        this.events = events;
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public SupplierPaymentOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> cheque = Set.copyOf(properties.chequeModeCodes());
        return new SupplierPaymentOptionsResponse(
                modes.activeModes(tenantId).stream().map(m -> new SupplierPaymentOptionsResponse.Mode(m.code(),
                        m.name(), cheque.contains(m.code()))).toList(),
                !cheque.isEmpty(),
                branches.open(tenantId).stream().map(b -> new SupplierPaymentOptionsResponse.Branch(b.id(), b.name(),
                        b.headOffice())).toList(),
                new SupplierPaymentOptionsResponse.Limits(properties.maxFutureDays(), properties.maxPdcDays(),
                        properties.maxAllocations(), SettlementForm.REFERENCE_MAX, SettlementForm.CHEQUE_NO_MAX,
                        SettlementForm.CHEQUE_BANK_MAX, SettlementForm.REASON_MAX),
                form.today(), properties.countPdcBeforeClearance());
    }

    @Transactional(readOnly = true)
    public SupplierPaymentPageResponse list(UUID supplierId, SettlementStatusFilter status, LocalDate from, LocalDate to,
            String q, int page, int size) {
        SettlementForm.requireRange(KIND, from, to);
        UUID tenantId = TenantContext.requireTenantId();
        SettlementFilter filter = new SettlementFilter(tenantId, supplierId, SettlementForm.status(status), from, to,
                SettlementForm.search(KIND, q), null);
        Page<SupplierPayment> found = payments.findAll(filter.toSpecification(),
                Paging.at(page, size).withSort(SettlementFilter.NEWEST));
        Map<UUID, BigDecimal> allocated = allocations.totals(tenantId, found.map(SupplierPayment::getId).toList());
        Map<UUID, String> names = suppliers.names(tenantId,
                found.stream().map(SupplierPayment::getPartyId).collect(Collectors.toSet()));
        Map<UUID, String> branchNames = branchNames(tenantId);
        SettlementFilter every = filter.anyStatus();
        SettlementSummary s = SettlementSummary.of(totals.groups(SupplierPayment.class, every),
                totals.allocated(SupplierPayment.class, SupplierPaymentAllocation.class, every));
        return new SupplierPaymentPageResponse(found.stream().map(p -> {
            BigDecimal part = allocated.getOrDefault(p.getId(), BigDecimal.ZERO);
            return mapper.toSummary(p, branchNames.get(p.getBranchId()), names.get(p.getPartyId()), part,
                    p.getAmount().subtract(part));
        }).toList(), new SupplierPaymentPageResponse.Totals(s.all(), s.recorded(), s.cleared(), s.reversed(),
                AmountText.four(s.paid()), AmountText.four(s.onAccount()), s.pendingCount(),
                AmountText.four(s.pendingAmount())), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public SupplierPaymentDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(payments.findByTenantIdAndId(tenantId, id).orElseThrow(SupplierPaymentService::notFound));
    }

    // ------------------------------------------------------------------ record

    @Transactional
    public Recorded record(RecordSupplierPaymentRequest r, String idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        // Checks that need no data first, so a bad request is refused the same way every time.
        Checked in = form.check(KIND, new Typed(r.supplierId(), r.branchId(), r.paymentDate(), r.amount(), r.modeCode(),
                r.reference(), r.chequeNo(), r.chequeDate(), r.chequeBank(), r.allocations() == null ? List.of()
                        : r.allocations().stream().map(a -> new TypedAllocation(a.invoiceId(), a.amount())).toList()));
        String requestHash = in.hash();

        payments.lock("supplier_payment:key:" + tenantId + ":" + userId + ":" + idempotencyKey);
        Optional<SupplierPayment> earlier =
                payments.findByTenantIdAndCreatedByAndIdempotencyKey(tenantId, userId, idempotencyKey);
        if (earlier.isPresent()) {
            if (!requestHash.equals(earlier.get().getRequestHash())) {
                throw PaymentErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                        "This Idempotency-Key was already used for a different payment.");
            }
            return new Recorded(detail(earlier.get()), true); // the original, never a second payment
        }

        SupplierRef supplier = suppliers.find(tenantId, in.partyId()).orElseThrow(PaymentErrors::supplierNotFound);
        BranchSummary branch = form.branch(KIND, tenantId, in.branchId());
        form.requireDateAllowed(KIND, in.docDate());
        var mode = form.mode(KIND, tenantId, in);

        // One writer per supplier from here, so two payments cannot both fill the same bill.
        lockSupplier(tenantId, supplier.id());
        requireOpen(tenantId, supplier.id(), branch.id(), in.allocations());

        UUID fyId = form.financialYear(KIND, branch.id(), in.docDate());
        // Same transaction as the insert below: a failed payment gives its number back (no gaps).
        String docNo = numbers.next(branch.id(), DOC_TYPE, fyId, null).number();
        Instant now = clock.instant();
        SupplierPayment payment = payments.saveAndFlush(new SupplierPayment(tenantId, new Facts(branch.id(), fyId, docNo,
                supplier.id(), in.docDate(), in.amount(), mode.code(), mode.name(), in.reference(), in.cheque(),
                idempotencyKey, requestHash), userId, now));
        allocations.saveAllAndFlush(in.allocations().stream()
                .map(a -> new SupplierPaymentAllocation(payment, a.invoiceId(), a.amount(), userId, now)).toList());

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("status", payment.getStatus().name());
        after.put("supplierId", supplier.id());
        after.put("branchId", branch.id());
        after.put("paymentDate", in.docDate().toString());
        after.put("amount", in.amount().toPlainString());
        after.put("mode", mode.code());
        after.put("allocations", in.allocations().stream()
                .map(a -> Map.of("invoiceId", a.invoiceId(), "amount", a.amount().toPlainString())).toList());
        if (in.chequeNo() != null) {
            after.put("chequeDate", in.chequeDate().toString()); // the cheque number and bank are not audited
            after.put("postDated", payment.isPostDated());
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPLIER_PAYMENT, payment.getId(),
                "Recorded payment " + docNo + " of " + in.amount().toPlainString() + " to " + supplier.name())
                .after(after));
        events.publishEvent(new SupplierPaymentRecorded(tenantId, branch.id(), payment.getId(), docNo, in.docDate(),
                supplier.id(), in.amount(), mode.code()));
        return new Recorded(detail(payment), false);
    }

    // ------------------------------------------------------------------ clear and reverse

    /** A cheque the bank has paid. Only a RECORDED payment that has cheque details. */
    @Transactional
    public SupplierPaymentDetailResponse clear(UUID id, long version) {
        SupplierPayment payment = lockForChange(id, version);
        if (payment.getCheque() == null) {
            throw SettlementForm.wrongState(KIND, "Only a payment made by cheque can be marked cleared.");
        }
        if (payment.getStatus() != SettlementStatus.RECORDED) {
            throw SettlementForm.wrongState(KIND, "Only a recorded cheque can be marked cleared.");
        }
        SettlementStatus before = payment.getStatus();
        payment.clear(userId(), clock.instant());
        payments.saveAndFlush(payment);
        audit.record(AuditEvent.of(AuditAction.CLEAR, AuditEntity.SUPPLIER_PAYMENT, id,
                "Marked the cheque of payment " + payment.getDocNo() + " as cleared")
                .before(Map.of("status", before.name())).after(Map.of("status", payment.getStatus().name())));
        return detail(payment);
    }

    /** Final: the payment stops counting on the supplier pages. To correct it, record a new one. */
    @Transactional
    public SupplierPaymentDetailResponse reverse(UUID id, long version, String typedReason) {
        String reason = SettlementForm.reason(typedReason);
        SupplierPayment payment = lockForChange(id, version);
        if (payment.isReversed()) {
            throw SettlementForm.wrongState(KIND, "This payment has already been reversed.");
        }
        UUID tenantId = payment.getTenantId();
        lockSupplier(tenantId, payment.getPartyId());
        SettlementStatus before = payment.getStatus();
        payment.reverse(reason, userId(), clock.instant());
        payments.saveAndFlush(payment);
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.SUPPLIER_PAYMENT, id,
                "Reversed payment " + payment.getDocNo() + " of " + payment.getAmount().toPlainString())
                .before(Map.of("status", before.name()))
                .after(Map.of("status", payment.getStatus().name(), "reason", reason)));
        events.publishEvent(new SupplierPaymentReversed(tenantId, payment.getBranchId(), id, payment.getDocNo(),
                form.today()));
        return detail(payment);
    }

    // ------------------------------------------------------------------ open bills

    /**
     * What is still open on each posted bill of the supplier, by the SAME maths as the Supplier outstanding page:
     * payments allocated to a bill first, then debit notes and payments on account clear the oldest bills. Counts every
     * payment that is not reversed (a post-dated cheque too: it is already allocated).
     */
    private Map<UUID, BigDecimal> openAmounts(UUID tenantId, UUID supplierId) {
        SupplierTerms.Terms t = terms.find(tenantId, supplierId).orElse(new SupplierTerms.Terms(null, null, null));
        List<Doc> docs = new ArrayList<>();
        invoices.postedInvoices(tenantId, supplierId).forEach(i -> docs.add(new Doc(DocType.PURCHASE_INVOICE, i.id(),
                i.docNo(), i.docDate(), i.branchId(), i.branchName(), i.amount())));
        debitNotes.postedDebitNotes(tenantId, supplierId).forEach(d -> docs.add(new Doc(DocType.DEBIT_NOTE, d.id(),
                d.docNo(), d.docDate(), d.branchId(), d.branchName(), d.amount())));
        Map<UUID, Map<UUID, BigDecimal>> allocated = allocations.byDocument(tenantId, List.of(supplierId));
        List<PaymentFact> facts = new ArrayList<>();
        for (Counted p : payments.findCounted(tenantId, List.of(supplierId), true)) {
            docs.add(new Doc(DocType.PAYMENT, p.getId(), p.getDocNo(), p.getDocDate(), p.getBranchId(), null,
                    p.getAmount()));
            facts.add(new PaymentFact(p.getId(), p.getAmount(), allocated.getOrDefault(p.getId(), Map.of())));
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

    /** Every line must be a posted bill of this supplier and branch, with at least that much still open. */
    private void requireOpen(UUID tenantId, UUID supplierId, UUID branchId, List<Allocation> lines) {
        if (lines.isEmpty()) {
            return;
        }
        Map<UUID, InvoiceRef> bills = bills(tenantId, lines.stream().map(Allocation::invoiceId).toList());
        Map<UUID, BigDecimal> open = openAmounts(tenantId, supplierId);
        for (int i = 0; i < lines.size(); i++) {
            Allocation a = lines.get(i);
            InvoiceRef bill = bills.get(a.invoiceId());
            String field = "allocations[" + i + "].amount";
            // Another tenant's, a draft, a reversed or another supplier's invoice are all the same refusal.
            if (bill == null || !supplierId.equals(bill.supplierId()) || !"POSTED".equals(bill.status())) {
                throw PaymentErrors.refused("PAYMENT_INVOICE_INVALID",
                        "Allocate only to posted bills of this supplier.").setProperty("field", field);
            }
            if (!branchId.equals(bill.branchId())) {
                throw PaymentErrors.refused("PAYMENT_INVOICE_BRANCH_MISMATCH",
                        "Bill " + bill.docNo() + " belongs to another branch than this payment.")
                        .setProperty("field", field);
            }
            BigDecimal left = open.getOrDefault(bill.id(), BigDecimal.ZERO);
            if (a.amount().compareTo(left) > 0) {
                throw PaymentErrors.refused("PAYMENT_ALLOCATION_EXCEEDS_OPEN",
                        "Bill " + bill.docNo() + " has only " + AmountText.four(left) + " still open.")
                        .setProperty("field", field).setProperty("invoiceId", bill.id())
                        .setProperty("open", AmountText.four(left));
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private void lockSupplier(UUID tenantId, UUID supplierId) {
        payments.lock("supplier_payment:supplier:" + tenantId + ":" + supplierId);
    }

    private SupplierPayment lockForChange(UUID id, long version) {
        SupplierPayment payment = payments.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(SupplierPaymentService::notFound);
        if (payment.getVersion() != version) {
            throw PaymentErrors.stale();
        }
        return payment;
    }

    private Map<UUID, InvoiceRef> bills(UUID tenantId, List<UUID> ids) {
        return invoices.invoices(tenantId, ids).stream().collect(Collectors.toMap(InvoiceRef::id, r -> r));
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
    }

    private SupplierPaymentDetailResponse detail(SupplierPayment p) {
        UUID tenantId = p.getTenantId();
        List<SupplierPaymentAllocation> lines =
                allocations.findByTenantIdAndDocumentIdOrderByCreatedAtAscIdAsc(tenantId, p.getId());
        BigDecimal part = lines.stream().map(SupplierPaymentAllocation::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<UUID, InvoiceRef> bills = bills(tenantId, lines.stream().map(SupplierPaymentAllocation::getInvoiceId).toList());
        String supplier = suppliers.find(tenantId, p.getPartyId()).map(SupplierRef::name).orElse(null);
        return mapper.toDetail(p, branchNames(tenantId).get(p.getBranchId()), supplier, part,
                p.getAmount().subtract(part), people.names(tenantId).get(p.getCreatedBy()), lines.stream().map(a -> {
                    InvoiceRef bill = bills.get(a.getInvoiceId());
                    return mapper.toLine(a, bill == null ? null : bill.docNo(), bill == null ? null : bill.docDate());
                }).toList());
    }

    private static UUID userId() {
        return TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
    }

    private static MarunthagamException notFound() {
        return PaymentErrors.notFound("PAYMENT_NOT_FOUND", "This payment doesn't exist.");
    }
}
