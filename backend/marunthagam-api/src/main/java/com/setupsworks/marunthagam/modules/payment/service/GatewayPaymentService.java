package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.payment.api.OnlineRefundMoved;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund.Status;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.OnlineRefundRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.OnlinePaymentPageResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.OnlinePaymentResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.payment.mapper.OnlinePaymentMapper;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentFilter;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentRefundRepository;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentRequestRepository;
import com.setupsworks.marunthagam.modules.payment.service.RazorpayClient.SeenRefund;
import com.setupsworks.marunthagam.modules.returns.api.RefundNotes;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * POS-08: the payments customers made online, and sending them back. Money that is on a bill goes back only against a
 * posted credit note settled by refund; money on no bill (or above what the bill used) goes back by itself. A refund whose
 * answer was never seen stays STARTING and counts as sent until Razorpay says otherwise; no database transaction is open
 * while it is called.
 */
@Service
public class GatewayPaymentService {

    private final PaymentGatewayService gateway;
    private final RazorpayClient razorpay;
    private final CounterPaymentService payments;
    private final OnlinePaymentRequestRepository requests;
    private final OnlinePaymentRefundRepository refunds;
    private final OnlinePaymentMapper mapper;
    private final RefundNotes notes;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final Clock clock;

    GatewayPaymentService(PaymentGatewayService gateway, RazorpayClient razorpay, CounterPaymentService payments,
            OnlinePaymentRequestRepository requests, OnlinePaymentRefundRepository refunds, OnlinePaymentMapper mapper,
            RefundNotes notes, BranchDirectory branches, BranchAccess branchAccess, AuditRecorder audit,
            ApplicationEventPublisher events, PlatformTransactionManager manager, Clock clock) {
        this.gateway = gateway;
        this.razorpay = razorpay;
        this.payments = payments;
        this.requests = requests;
        this.refunds = refunds;
        this.mapper = mapper;
        this.notes = notes;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.events = events;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    /** {@code show}: UNBILLED, PAID, REFUNDED or ALL. */
    public OnlinePaymentPageResponse list(String show, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        if (from != null && to != null && to.isBefore(from)) {
            throw PaymentErrors.refused("PAYMENT_DATE_RANGE_INVALID", "The end date is before the start date.")
                    .setProperty("field", "to");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        Collection<UUID> ids = branchId == null ? mine.keySet() : mine.containsKey(branchId) ? List.of(branchId) : List.of();
        OnlinePaymentFilter filter = new OnlinePaymentFilter(tenantId, ids, OnlinePaymentFilter.Show.valueOf(show),
                from == null ? null : from.atStartOfDay(SettlementForm.BUSINESS_ZONE).toInstant(),
                to == null ? null : to.plusDays(1).atStartOfDay(SettlementForm.BUSINESS_ZONE).toInstant());
        return tx.execute(s -> {
            Page<OnlinePaymentRequest> found = requests.findAll(filter.toSpecification(),
                    Paging.at(page, size).withSort(OnlinePaymentFilter.NEWEST));
            Map<UUID, List<OnlinePaymentRefund>> back = found.isEmpty() ? Map.of()
                    : refunds.findByTenantIdAndRequestIdInOrderByCreatedAtAscIdAsc(tenantId,
                            found.map(OnlinePaymentRequest::getId).toList()).stream()
                            .collect(Collectors.groupingBy(OnlinePaymentRefund::getRequestId));
            return new OnlinePaymentPageResponse(found.stream()
                    .map(r -> view(r, mine, back.getOrDefault(r.getId(), List.of()), List.of())).toList(),
                    page, size, found.getTotalElements(), found.getTotalPages());
        });
    }

    public OnlinePaymentResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, own(tenantId, id));
    }

    /** Asks Razorpay again, also about a request that was cancelled or ran out: late money is still the customer's. */
    public OnlinePaymentResponse check(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        payments.sync(tenantId, own(tenantId, id));
        for (OnlinePaymentRefund open : tx.execute(s -> refundsOf(tenantId, id))) {
            if (!open.getStatus().isFinal()) {
                send(tenantId, own(tenantId, id), open, true);
            }
        }
        return detail(tenantId, own(tenantId, id));
    }

    public OnlinePaymentResponse refund(UUID id, OnlineRefundRequest in, String key) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        OnlinePaymentRequest seen = own(tenantId, id);
        BigDecimal amount = new BigDecimal(in.amount());
        String reason = in.reason().strip();
        gateway.keys(tenantId); // 409 before anything is written
        // Null when this key already made a refund.
        OnlinePaymentRefund mine = tx.execute(s -> {
            if (in.creditNoteId() != null) {
                requests.serialize(tenantId, in.creditNoteId().toString());
            }
            OnlinePaymentRequest r = requests.findForUpdate(tenantId, id).orElseThrow();
            OnlinePaymentRefund before = refunds.findByTenantIdAndIdempotencyKey(tenantId, key).orElse(null);
            if (before != null) {
                if (!before.getRequestId().equals(id) || before.getAmount().compareTo(amount) != 0
                        || !Objects.equals(before.getCreditNoteId(), in.creditNoteId())
                        || !before.getReason().equals(reason)) {
                    throw PaymentErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                            "This request was already used for another refund.");
                }
                return null;
            }
            String noteNo = allow(tenantId, r, in.creditNoteId(), amount);
            OnlinePaymentRefund made = refunds.saveAndFlush(new OnlinePaymentRefund(r,
                    new OnlinePaymentRefund.Ask(in.creditNoteId(), noteNo, amount, reason), key, userId, clock.instant()));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ONLINE_REFUND, made.getId(), "Asked Razorpay to send back "
                    + amount.toPlainString() + " of payment " + r.getPaymentId() + ": " + reason));
            return made;
        });
        if (mine != null) {
            send(tenantId, seen, mine, false);
        }
        return detail(tenantId, own(tenantId, id));
    }

    /** Razorpay says this refund moved. One made in Razorpay's own dashboard is not ours and is ignored. */
    void seen(UUID tenantId, String providerRefundId) {
        tx.execute(s -> refunds.findFirstByTenantIdAndProviderRefundId(tenantId, providerRefundId)).ifPresent(refund ->
                send(tenantId, tx.execute(s -> requests.findByTenantIdAndId(tenantId, refund.getRequestId())).orElseThrow(),
                        refund, true));
    }

    /** What may go back now; returns the note's number. The request and the note are locked by the caller. */
    private String allow(UUID tenantId, OnlinePaymentRequest r, UUID noteId, BigDecimal amount) {
        if (!r.isPaid()) {
            throw PaymentErrors.conflict("PAYMENT_REQUEST_NOT_PAID", "This was not paid, so nothing can go back.");
        }
        if (amount.compareTo(BigDecimal.ONE) < 0) {
            throw refused("PAYMENT_REFUND_AMOUNT_TOO_SMALL", "Razorpay sends back ₹1 or more.");
        }
        List<OnlinePaymentRefund> before = refundsOf(tenantId, r.getId());
        if (noteId == null) {
            BigDecimal left = loose(r, before);
            if (amount.compareTo(left) > 0) {
                throw left.signum() == 0 && r.getInvoiceId() != null
                        ? refused("PAYMENT_REFUND_NEEDS_RETURN", "This money is on bill " + r.getInvoiceNo()
                                + ". Post a sales return with a refund first, then send it back here.")
                        : refused("PAYMENT_REFUND_TOO_MUCH", "Only ₹" + AmountText.two(left) + " can go back.");
            }
            return null;
        }
        RefundNotes.Note note = notesOf(tenantId, r).stream().filter(n -> n.id().equals(noteId)).findFirst()
                .orElseThrow(() -> PaymentErrors.refused("PAYMENT_REFUND_NOTE_INVALID",
                        "Choose a posted credit note of this bill that is settled by refund.")
                        .setProperty("field", "creditNoteId"));
        BigDecimal left = left(tenantId, billedLeft(r, before), note);
        if (amount.compareTo(left) > 0) {
            throw refused("PAYMENT_REFUND_TOO_MUCH", "Only ₹" + AmountText.two(left) + " can go back for this credit note.");
        }
        return note.docNo();
    }

    /** Sends a refund, or reads one back, and keeps the answer. */
    private void send(UUID tenantId, OnlinePaymentRequest r, OnlinePaymentRefund refund, boolean again) {
        razorpay.refund(gateway.keys(tenantId), r.getPaymentId(), refund, again)
                .ifPresent(answer -> tx.executeWithoutResult(s -> moved(tenantId, r, refund, answer)));
    }

    private void moved(UUID tenantId, OnlinePaymentRequest r, OnlinePaymentRefund sent, SeenRefund answer) {
        if (sent.getCreditNoteId() != null) {
            requests.serialize(tenantId, sent.getCreditNoteId().toString());
        }
        OnlinePaymentRefund now = refunds.findForUpdate(tenantId, sent.getId()).orElseThrow();
        boolean wasTaken = now.getStatus() == Status.PENDING;
        if (!now.move(answer.status(), answer.providerId(), answer.failure(), TenantContext.userId().orElse(null),
                clock.instant())) {
            return;
        }
        refunds.saveAndFlush(now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_REFUND, now.getId(), switch (now.getStatus()) {
            case PROCESSED -> "Razorpay sent back " + now.getAmount().toPlainString() + " of payment " + r.getPaymentId();
            case FAILED -> "Refund of payment " + r.getPaymentId() + " failed";
            default -> "Razorpay took the refund of payment " + r.getPaymentId();
        }));
        boolean failed = !now.isLive();
        // The books move when the provider takes the money, and back when it fails after that.
        if (now.getCreditNoteId() != null && wasTaken == failed) {
            UUID branch = notesOf(tenantId, r).stream().filter(n -> n.id().equals(now.getCreditNoteId()))
                    .map(RefundNotes.Note::branchId).findFirst().orElse(r.getBranchId());
            events.publishEvent(new OnlineRefundMoved(tenantId, branch, now.getId(), failed, now.getAmount(),
                    LocalDate.now(clock), now.getCreditNoteNo()));
        }
    }

    private List<OnlinePaymentRefund> refundsOf(UUID tenantId, UUID requestId) {
        return refunds.findByTenantIdAndRequestIdInOrderByCreatedAtAscIdAsc(tenantId, List.of(requestId));
    }

    private List<RefundNotes.Note> notesOf(UUID tenantId, OnlinePaymentRequest r) {
        return r.getInvoiceId() == null ? List.of() : notes.ofInvoice(tenantId, r.getInvoiceId());
    }

    private static BigDecimal sum(List<OnlinePaymentRefund> all, boolean withNote) {
        return all.stream().filter(f -> f.isLive() && (f.getCreditNoteId() != null) == withNote)
                .map(OnlinePaymentRefund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Paid, on no bill, and not sent back yet. */
    private static BigDecimal loose(OnlinePaymentRequest r, List<OnlinePaymentRefund> all) {
        if (!r.isPaid()) {
            return BigDecimal.ZERO;
        }
        BigDecimal billed = r.getBilled() == null ? BigDecimal.ZERO : r.getBilled();
        return r.getAmount().subtract(billed).subtract(sum(all, false)).max(BigDecimal.ZERO);
    }

    private static BigDecimal billedLeft(OnlinePaymentRequest r, List<OnlinePaymentRefund> all) {
        return r.getBilled() == null ? BigDecimal.ZERO : r.getBilled().subtract(sum(all, true)).max(BigDecimal.ZERO);
    }

    /** What this note can still pay out of the money its bill used. */
    private BigDecimal left(UUID tenantId, BigDecimal billedLeft, RefundNotes.Note note) {
        return billedLeft.min(note.total().subtract(refunds.sumPaidOut(tenantId, note.id()))).max(BigDecimal.ZERO);
    }

    private OnlinePaymentResponse detail(UUID tenantId, OnlinePaymentRequest r) {
        return tx.execute(s -> {
            List<OnlinePaymentRefund> back = refundsOf(tenantId, r.getId());
            BigDecimal billedLeft = billedLeft(r, back);
            List<OnlinePaymentResponse.Note> open = notesOf(tenantId, r).stream()
                    .map(n -> new OnlinePaymentResponse.Note(n.id(), n.docNo(), n.date(), AmountText.two(n.total()),
                            AmountText.two(left(tenantId, billedLeft, n))))
                    .filter(n -> new BigDecimal(n.left()).signum() > 0).toList();
            return view(r, mine(tenantId), back, open);
        });
    }

    private OnlinePaymentResponse view(OnlinePaymentRequest r, Map<UUID, String> branchNames,
            List<OnlinePaymentRefund> back, List<OnlinePaymentResponse.Note> open) {
        return mapper.toResponse(r, branchNames.get(r.getBranchId()), sum(back, true).add(sum(back, false)),
                loose(r, back), back, open);
    }

    private OnlinePaymentRequest own(UUID tenantId, UUID id) {
        return tx.execute(s -> requests.findByTenantIdAndId(tenantId, id))
                .filter(r -> mine(tenantId).containsKey(r.getBranchId())).orElseThrow(CounterPaymentService::notFound);
    }

    /** The branches this person works at, by name. */
    private Map<UUID, String> mine(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Collection<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElseThrow(),
                all.stream().map(BranchSummary::id).toList());
        Map<UUID, String> out = new LinkedHashMap<>();
        all.stream().filter(b -> usable.contains(b.id())).forEach(b -> out.put(b.id(), b.name()));
        return out;
    }

    private static MarunthagamException refused(String code, String message) {
        return PaymentErrors.refused(code, message).setProperty("field", "amount");
    }
}
