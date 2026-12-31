package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.payment.api.CollectorScope;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices.Open;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptRecorded;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptReversed;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceipt;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceiptAllocation;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementDocument.Facts;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;
import com.setupsworks.marunthagam.modules.payment.dto.request.RecordCustomerReceiptRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.SettlementStatusFilter;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionCustomerResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionInvoiceResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptPageResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.payment.mapper.SettlementMapper;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptAllocationRepository;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptRepository;
import com.setupsworks.marunthagam.modules.payment.repository.SettlementFilter;
import com.setupsworks.marunthagam.modules.payment.repository.SettlementTotals;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Allocation;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Checked;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Kind;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.Typed;
import com.setupsworks.marunthagam.modules.payment.service.SettlementForm.TypedAllocation;
import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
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

    public static final String MANAGE = "payment.customer.manage";
    /** MOB-03: record a receipt only. Without MANAGE it is held to {@link CollectorScope} and to the person's own receipts. */
    private static final String COLLECT = "payment.collection.record";

    /** What was written, and whether it was a replay of an earlier request with the same Idempotency-Key. */
    public record Recorded(CustomerReceiptDetailResponse receipt, boolean replayed) {
    }

    /** The document type of the number series (a code in the platform {@code document_type} list, V202612201000). */
    private static final String DOC_TYPE = "RCT";
    private static final Kind KIND = Kind.RECEIPT;

    private final CustomerReceiptRepository receipts;
    private final CustomerReceiptAllocationRepository allocations;
    private final SettlementTotals totals;
    private final SettlementMapper mapper;
    private final SettlementForm form;
    private final SupplierPaymentProperties properties;
    private final CustomerTerms customers;
    private final CustomerOpenInvoices openInvoices;
    private final PaymentModeLookup modes;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final CollectorScope collectors;
    private final CompanyDirectory companies;

    CustomerReceiptService(CustomerReceiptRepository receipts, CustomerReceiptAllocationRepository allocations,
            SettlementTotals totals, SettlementMapper mapper, SettlementForm form,
            SupplierPaymentProperties properties, CustomerTerms customers, CustomerOpenInvoices openInvoices,
            PaymentModeLookup modes, BranchDirectory branches, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, AuditPeople people, Clock clock,
            ApplicationEventPublisher events, CollectorScope collectors, CompanyDirectory companies) {
        this.receipts = receipts;
        this.allocations = allocations;
        this.totals = totals;
        this.mapper = mapper;
        this.form = form;
        this.properties = properties;
        this.customers = customers;
        this.openInvoices = openInvoices;
        this.modes = modes;
        this.branches = branches;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.clock = clock;
        this.events = events;
        this.collectors = collectors;
        this.companies = companies;
    }

    // ------------------------------------------------------------------ what a collector may take

    /** MOB-03: the collector's own customers. Empty for a login that is nobody's salesman (office staff search instead). */
    @Transactional(readOnly = true)
    public List<CollectionCustomerResponse> collectionCustomers() {
        return collectors.of(TenantContext.requireTenantId(), userId()).customers().stream()
                .map(mapper::toResponse).toList();
    }

    /** MOB-03: what a customer still owes at one branch, oldest due first, from the same maths as the allocation check. */
    @Transactional(readOnly = true)
    public List<CollectionInvoiceResponse> collectionInvoices(UUID customerId, UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (scoped()) {
            requireInScope(collectors.of(tenantId, userId()), customerId, branchId);
        } else if (customers.find(tenantId, customerId).isEmpty()) {
            throw customerNotFound();
        }
        return openInvoices.openInvoices(tenantId, customerId).stream().filter(o -> o.branchId().equals(branchId))
                .map(mapper::toResponse).toList();
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public CustomerReceiptOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> cheque = Set.copyOf(properties.chequeModeCodes());
        CollectorScope.Scope scope = scoped() ? collectors.of(tenantId, userId()) : null;
        String business = companies.registrations().stream().findFirst()
                .map(c -> c.tradeName() == null || c.tradeName().isBlank() ? c.legalName() : c.tradeName()).orElse(null);
        return new CustomerReceiptOptionsResponse(
                modes.activeModes(tenantId).stream().map(m -> new CustomerReceiptOptionsResponse.Mode(m.code(),
                        m.name(), cheque.contains(m.code()))).toList(),
                !cheque.isEmpty(),
                branches.open(tenantId).stream().filter(b -> scope == null || scope.branchIds().contains(b.id()))
                        .map(b -> new CustomerReceiptOptionsResponse.Branch(b.id(), b.name(), b.headOffice())).toList(),
                new CustomerReceiptOptionsResponse.Limits(properties.maxFutureDays(), properties.maxPdcDays(),
                        properties.maxAllocations(), SettlementForm.REFERENCE_MAX, SettlementForm.CHEQUE_NO_MAX,
                        SettlementForm.CHEQUE_BANK_MAX, SettlementForm.REASON_MAX),
                form.today(), properties.countPdcBeforeClearance(), business);
    }

    @Transactional(readOnly = true)
    public CustomerReceiptPageResponse list(UUID customerId, SettlementStatusFilter status, LocalDate from, LocalDate to,
            String q, int page, int size) {
        SettlementForm.requireRange(KIND, from, to);
        UUID tenantId = TenantContext.requireTenantId();
        SettlementFilter filter = new SettlementFilter(tenantId, customerId, SettlementForm.status(status), from, to,
                SettlementForm.search(KIND, q), scoped() ? userId() : null);
        Page<CustomerReceipt> found = receipts.findAll(filter.toSpecification(),
                Paging.at(page, size).withSort(SettlementFilter.NEWEST));
        Map<UUID, BigDecimal> allocated = allocations.totals(tenantId, found.map(CustomerReceipt::getId).toList());
        Map<UUID, String> names = new HashMap<>();
        found.stream().map(CustomerReceipt::getPartyId).distinct()
                .forEach(id -> customers.find(tenantId, id).ifPresent(c -> names.put(id, c.name())));
        Map<UUID, String> branchNames = branchNames(tenantId);
        SettlementFilter every = filter.anyStatus();
        SettlementSummary s = SettlementSummary.of(totals.groups(CustomerReceipt.class, every),
                totals.allocated(CustomerReceipt.class, CustomerReceiptAllocation.class, every));
        return new CustomerReceiptPageResponse(found.stream().map(r -> {
            BigDecimal part = allocated.getOrDefault(r.getId(), BigDecimal.ZERO);
            return mapper.toSummary(r, branchNames.get(r.getBranchId()), names.get(r.getPartyId()), part,
                    r.getAmount().subtract(part));
        }).toList(), new CustomerReceiptPageResponse.Totals(s.all(), s.recorded(), s.cleared(), s.reversed(),
                AmountText.four(s.paid()), AmountText.four(s.onAccount()), s.pendingCount(),
                AmountText.four(s.pendingAmount())), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public CustomerReceiptDetailResponse get(UUID id) {
        CustomerReceipt receipt = receipts.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(CustomerReceiptService::notFound);
        if (scoped() && !receipt.getCreatedBy().equals(userId())) {
            throw notFound();
        }
        return detail(receipt);
    }

    // ------------------------------------------------------------------ record

    @Transactional
    public Recorded record(RecordCustomerReceiptRequest r, String idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        // Checks that need no data first, so a bad request is refused the same way every time.
        Checked in = form.check(KIND, new Typed(r.customerId(), r.branchId(), r.receiptDate(), r.amount(), r.modeCode(),
                r.reference(), r.chequeNo(), r.chequeDate(), r.chequeBank(), r.allocations() == null ? List.of()
                        : r.allocations().stream().map(a -> new TypedAllocation(a.invoiceId(), a.amount())).toList()));
        String requestHash = in.hash();

        receipts.lock("customer_receipt:key:" + tenantId + ":" + userId + ":" + idempotencyKey);
        Optional<CustomerReceipt> earlier =
                receipts.findByTenantIdAndCreatedByAndIdempotencyKey(tenantId, userId, idempotencyKey);
        if (earlier.isPresent()) {
            if (!requestHash.equals(earlier.get().getRequestHash())) {
                throw PaymentErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                        "This Idempotency-Key was already used for a different payment.");
            }
            return new Recorded(detail(earlier.get()), true); // the original, never a second receipt
        }

        if (scoped()) {
            CollectorScope.Scope scope = collectors.of(tenantId, userId);
            requireInScope(scope, in.partyId(), in.branchId());
            if (in.docDate().isBefore(scope.earliestDate())) {
                throw PaymentErrors.refused("RECEIPT_DATE_INVALID", "A collection can be dated "
                        + scope.earliestDate() + " or later. Ask the office to enter an older one.")
                        .setProperty("field", "receiptDate");
            }
        }
        CustomerTerms.Terms customer = customers.find(tenantId, in.partyId())
                .orElseThrow(CustomerReceiptService::customerNotFound);
        BranchSummary branch = form.branch(KIND, tenantId, in.branchId());
        form.requireDateAllowed(KIND, in.docDate());
        var mode = form.mode(KIND, tenantId, in);

        // One writer per customer from here, so two receipts cannot both fill the same bill.
        lockCustomer(tenantId, in.partyId());
        Map<UUID, Open> bills = requireOpen(tenantId, in.partyId(), branch.id(), in.allocations());

        UUID fyId = form.financialYear(KIND, branch.id(), in.docDate());
        // Same transaction as the insert below: a failed receipt gives its number back (no gaps).
        String docNo = numbers.next(branch.id(), DOC_TYPE, fyId, null).number();
        Instant now = clock.instant();
        CustomerReceipt receipt = receipts.saveAndFlush(new CustomerReceipt(tenantId, new Facts(branch.id(), fyId, docNo,
                in.partyId(), in.docDate(), in.amount(), mode.code(), mode.name(), in.reference(), in.cheque(),
                idempotencyKey, requestHash), userId, now));
        List<CustomerReceiptAllocation> lines = new ArrayList<>();
        for (Allocation a : in.allocations()) {
            Open bill = bills.get(a.invoiceId());
            lines.add(new CustomerReceiptAllocation(receipt, a.invoiceId(), a.amount(), bill.docNo(), bill.docDate(),
                    userId, now));
        }
        allocations.saveAllAndFlush(lines);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("docNo", docNo);
        after.put("status", receipt.getStatus().name());
        after.put("customerId", in.partyId());
        after.put("branchId", branch.id());
        after.put("receiptDate", in.docDate().toString());
        after.put("amount", in.amount().toPlainString());
        after.put("mode", mode.code());
        after.put("allocations", in.allocations().stream()
                .map(a -> Map.of("invoiceId", a.invoiceId(), "amount", a.amount().toPlainString())).toList());
        if (in.chequeNo() != null) {
            after.put("chequeDate", in.chequeDate().toString()); // the cheque number and bank are not audited
            after.put("postDated", receipt.isPostDated());
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_RECEIPT, receipt.getId(),
                "Recorded receipt " + docNo + " of " + in.amount().toPlainString() + " to " + customer.name())
                .after(after));
        events.publishEvent(new CustomerReceiptRecorded(tenantId, branch.id(), receipt.getId(), docNo, in.docDate(),
                in.partyId(), customer.name(), in.amount(), mode.code()));
        return new Recorded(detail(receipt), false);
    }

    // ------------------------------------------------------------------ clear and reverse

    /** A cheque the bank has paid. Only a RECORDED receipt that has cheque details. */
    @Transactional
    public CustomerReceiptDetailResponse clear(UUID id, long version) {
        CustomerReceipt receipt = lockForChange(id, version);
        if (receipt.getCheque() == null) {
            throw SettlementForm.wrongState(KIND, "Only a receipt made by cheque can be marked cleared.");
        }
        if (receipt.getStatus() != SettlementStatus.RECORDED) {
            throw SettlementForm.wrongState(KIND, "Only a recorded cheque can be marked cleared.");
        }
        SettlementStatus before = receipt.getStatus();
        receipt.clear(userId(), clock.instant());
        receipts.saveAndFlush(receipt);
        audit.record(AuditEvent.of(AuditAction.CLEAR, AuditEntity.CUSTOMER_RECEIPT, id,
                "Marked the cheque of payment " + receipt.getDocNo() + " as cleared")
                .before(Map.of("status", before.name())).after(Map.of("status", receipt.getStatus().name())));
        return detail(receipt);
    }

    /** Final: the receipt stops counting on the customer pages. To correct it, record a new one. */
    @Transactional
    public CustomerReceiptDetailResponse reverse(UUID id, long version, String typedReason) {
        String reason = SettlementForm.reason(typedReason);
        CustomerReceipt receipt = lockForChange(id, version);
        if (receipt.isReversed()) {
            throw SettlementForm.wrongState(KIND, "This receipt has already been reversed.");
        }
        UUID tenantId = receipt.getTenantId();
        lockCustomer(tenantId, receipt.getPartyId());
        SettlementStatus before = receipt.getStatus();
        receipt.reverse(reason, userId(), clock.instant());
        receipts.saveAndFlush(receipt);
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.CUSTOMER_RECEIPT, id,
                "Reversed receipt " + receipt.getDocNo() + " of " + receipt.getAmount().toPlainString())
                .before(Map.of("status", before.name()))
                .after(Map.of("status", receipt.getStatus().name(), "reason", reason)));
        events.publishEvent(new CustomerReceiptReversed(tenantId, receipt.getBranchId(), id, receipt.getDocNo(),
                form.today()));
        return detail(receipt);
    }

    // ------------------------------------------------------------------ helpers

    /** Every line must be an open posted invoice of this customer and branch, with at least that much still open. */
    private Map<UUID, Open> requireOpen(UUID tenantId, UUID customerId, UUID branchId, List<Allocation> lines) {
        if (lines.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Open> bills = openInvoices.openInvoices(tenantId, customerId).stream()
                .collect(Collectors.toMap(Open::invoiceId, o -> o));
        for (int i = 0; i < lines.size(); i++) {
            Allocation a = lines.get(i);
            Open bill = bills.get(a.invoiceId());
            String field = "allocations[" + i + "].amount";
            // Another tenant's, another customer's, a draft, cancelled or settled invoice are all the same refusal.
            if (bill == null) {
                throw PaymentErrors.refused("RECEIPT_INVOICE_INVALID",
                        "Allocate only to open invoices of this customer.").setProperty("field", field);
            }
            if (!branchId.equals(bill.branchId())) {
                throw PaymentErrors.refused("RECEIPT_INVOICE_BRANCH_MISMATCH",
                        "Invoice " + bill.docNo() + " belongs to another branch than this payment.")
                        .setProperty("field", field);
            }
            if (a.amount().compareTo(bill.open()) > 0) {
                throw PaymentErrors.refused("RECEIPT_ALLOCATION_EXCEEDS_OPEN",
                        "Invoice " + bill.docNo() + " has only " + AmountText.four(bill.open()) + " still open.")
                        .setProperty("field", field).setProperty("invoiceId", bill.invoiceId())
                        .setProperty("open", AmountText.four(bill.open()));
            }
        }
        return bills;
    }

    /** A field collector: may record, but is not office staff who manage receipts. */
    private boolean scoped() {
        return !permissions.has(MANAGE) && permissions.has(COLLECT);
    }

    private static void requireInScope(CollectorScope.Scope scope, UUID customerId, UUID branchId) {
        if (scope.customers().stream().noneMatch(c -> c.id().equals(customerId))) {
            throw customerNotFound();
        }
        if (!scope.branchIds().contains(branchId)) {
            throw SettlementForm.branchNotFound(KIND);
        }
    }

    private void lockCustomer(UUID tenantId, UUID customerId) {
        receipts.lock("customer_receipt:customer:" + tenantId + ":" + customerId);
    }

    private CustomerReceipt lockForChange(UUID id, long version) {
        CustomerReceipt receipt = receipts.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(CustomerReceiptService::notFound);
        if (receipt.getVersion() != version) {
            throw PaymentErrors.stale();
        }
        return receipt;
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return branches.branches(tenantId).stream().collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
    }

    private CustomerReceiptDetailResponse detail(CustomerReceipt r) {
        UUID tenantId = r.getTenantId();
        List<CustomerReceiptAllocation> lines =
                allocations.findByTenantIdAndDocumentIdOrderByCreatedAtAscIdAsc(tenantId, r.getId());
        BigDecimal part = lines.stream().map(CustomerReceiptAllocation::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String customer = customers.find(tenantId, r.getPartyId()).map(CustomerTerms.Terms::name).orElse(null);
        return mapper.toDetail(r, branchNames(tenantId).get(r.getBranchId()), customer, part,
                r.getAmount().subtract(part), people.names(tenantId).get(r.getCreatedBy()), lines);
    }

    private static UUID userId() {
        return TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
    }

    private static MarunthagamException customerNotFound() {
        return PaymentErrors.notFound("RECEIPT_SUPPLIER_NOT_FOUND", "This customer doesn't exist.");
    }

    static MarunthagamException notFound() {
        return PaymentErrors.notFound("RECEIPT_NOT_FOUND", "This receipt doesn't exist.");
    }
}
