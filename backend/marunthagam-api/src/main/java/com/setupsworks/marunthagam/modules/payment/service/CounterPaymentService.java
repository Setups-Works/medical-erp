package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest.Kind;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest.Status;
import com.setupsworks.marunthagam.modules.payment.dto.request.CounterPaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.CounterGatewayResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CounterPaymentResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.OnlinePaymentMapper;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentRequestRepository;
import com.setupsworks.marunthagam.modules.payment.service.RazorpayClient.Keys;
import com.setupsworks.marunthagam.modules.payment.service.RazorpayClient.NoAnswerException;
import com.setupsworks.marunthagam.modules.payment.service.RazorpayClient.Seen;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * POS-08: asks for a bill's amount through the business's own Razorpay account. With live keys it is a UPI QR any UPI app
 * scans; with test keys, or until Razorpay switches QR Codes on, a UPI-only payment link as a QR; "paid" comes only from
 * what Razorpay answers when it is read back. Nothing is posted here: the bill carries the payment id as its reference. No
 * database transaction is open while Razorpay is called.
 */
@Service
public class CounterPaymentService {

    /** Razorpay refuses a link that ends in less than 15 minutes. */
    private static final int SHORTEST_MINUTES = 16;
    /** Razorpay ends a UPI QR after two hours at the latest. */
    private static final int LONGEST_MINUTES = 115;

    private final PaymentGatewayService gateway;
    private final RazorpayClient razorpay;
    private final OnlinePaymentRequestRepository requests;
    private final OnlinePaymentMapper mapper;
    private final GatewayBillLink bills;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final PracticeCompanies practice;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Duration life;

    CounterPaymentService(PaymentGatewayService gateway, RazorpayClient razorpay,
            OnlinePaymentRequestRepository requests, OnlinePaymentMapper mapper, GatewayBillLink bills,
            BranchDirectory branches, BranchAccess branchAccess, PracticeCompanies practice, AuditRecorder audit,
            PlatformTransactionManager manager, Clock clock,
            @Value("${meno.payment.gateway.request-minutes:20}") int minutes) {
        this.gateway = gateway;
        this.razorpay = razorpay;
        this.requests = requests;
        this.mapper = mapper;
        this.bills = bills;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.practice = practice;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.life = Duration.ofMinutes(Math.clamp(minutes, SHORTEST_MINUTES, LONGEST_MINUTES));
    }

    /** What the counter may know about the connection: never the key. */
    public CounterGatewayResponse ready() {
        UUID tenantId = TenantContext.requireTenantId();
        String keyId = gateway.enabledKeyId(tenantId);
        boolean on = keyId != null && !practice.isPractice(tenantId);
        return new CounterGatewayResponse(on, on && Keys.test(keyId));
    }

    public CounterPaymentResponse ask(CounterPaymentRequest in, String key) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        BigDecimal amount = new BigDecimal(in.amount());
        if (amount.compareTo(BigDecimal.ONE) < 0) {
            throw PaymentErrors.refused("PAYMENT_REQUEST_AMOUNT_TOO_SMALL", "Razorpay takes ₹1 or more.")
                    .setProperty("field", "amount");
        }
        requireBranch(tenantId, userId, in.branchId());
        if (!ready().ready()) {
            throw PaymentErrors.conflict("PAYMENT_GATEWAY_OFF",
                    "Razorpay is not switched on. Check it in Integrations.");
        }
        Keys keys = gateway.keys(tenantId);
        // Null when this key was already used.
        UUID id = tx.execute(s -> {
            requests.lock("counter_payment:key:" + tenantId + ":" + key);
            return requests.findByTenantIdAndIdempotencyKey(tenantId, key).isPresent() ? null
                    : requests.saveAndFlush(new OnlinePaymentRequest(tenantId, in.branchId(), key, amount, userId,
                            clock.instant())).getId();
        });
        if (id == null) {
            return replay(tenantId, key, in.branchId(), amount);
        }
        Seen made;
        try {
            made = razorpay.ask(keys, id, amount, clock.instant().plus(life));
        } catch (NoAnswerException e) {
            // A link Razorpay made without our seeing the answer was never shown to anyone, and ends by itself.
            tx.executeWithoutResult(s -> {
                OnlinePaymentRequest r = requests.findForUpdate(tenantId, id).orElseThrow();
                r.move(Status.FAILED, null, null, userId, clock.instant());
                requests.saveAndFlush(r);
            });
            throw PaymentErrors.gatewayUnavailable();
        }
        tx.executeWithoutResult(s -> {
            OnlinePaymentRequest r = requests.findForUpdate(tenantId, id).orElseThrow();
            r.made(made.link());
            r.move(made.status(), made.paymentId(), made.paidAt(), userId, clock.instant());
            requests.saveAndFlush(r);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_RECEIPT, id,
                    "Asked for a counter payment of " + amount.toPlainString() + " through Razorpay"));
        });
        return shown(find(tenantId, id));
    }

    /** Reads the link back from Razorpay. */
    public CounterPaymentResponse check(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        OnlinePaymentRequest r = own(tenantId, id);
        return view(r.getStatus() == Status.WAITING ? sync(tenantId, r) : r);
    }

    /**
     * Reads one request back from Razorpay and keeps what it says: the one path of the counter, the webhook and "Check
     * again". The caller has checked who may ask.
     */
    OnlinePaymentRequest sync(UUID tenantId, OnlinePaymentRequest r) {
        if (r.getLinkId() == null || r.isPaid()) {
            return r;
        }
        try {
            return save(tenantId, r, razorpay.read(gateway.keys(tenantId), r));
        } catch (NoAnswerException e) {
            throw PaymentErrors.gatewayUnavailable();
        }
    }

    /** Stops the link being paid. If the customer paid first, the answer is PAID and nothing is cancelled. */
    public CounterPaymentResponse cancel(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        OnlinePaymentRequest r = own(tenantId, id);
        if (r.getStatus() != Status.WAITING) {
            return view(r);
        }
        try {
            return view(save(tenantId, r, razorpay.cancel(gateway.keys(tenantId), r)));
        } catch (NoAnswerException e) {
            throw PaymentErrors.gatewayUnavailable();
        }
    }

    private OnlinePaymentRequest save(UUID tenantId, OnlinePaymentRequest before, Seen seen) {
        return tx.execute(s -> {
            OnlinePaymentRequest r = requests.findForUpdate(tenantId, before.getId()).orElseThrow();
            if (!r.move(seen.status(), seen.paymentId(), seen.paidAt(), TenantContext.userId().orElse(null),
                    clock.instant())) {
                return r;
            }
            requests.saveAndFlush(r);
            if (seen.paymentId() != null) {
                bills.paid(tenantId, seen.paymentId());
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_RECEIPT, r.getId(), r.isPaid()
                    ? "Razorpay confirmed a counter payment of " + r.getAmount().toPlainString()
                    : "Counter payment through Razorpay ended: " + r.getStatus()));
            return r;
        });
    }

    private CounterPaymentResponse replay(UUID tenantId, String key, UUID branchId, BigDecimal amount) {
        OnlinePaymentRequest r = tx.execute(s -> requests.findByTenantIdAndIdempotencyKey(tenantId, key)).orElseThrow();
        if (!r.getBranchId().equals(branchId) || r.getAmount().compareTo(amount) != 0) {
            throw PaymentErrors.refused("COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for another payment.");
        }
        if (r.getStatus() == Status.FAILED) {
            throw PaymentErrors.gatewayUnavailable();
        }
        if (r.getStatus() == Status.STARTING) {
            throw PaymentErrors.conflict("PAYMENT_REQUEST_IN_PROGRESS", "The QR is still being made. Try again.");
        }
        return shown(r);
    }

    private CounterPaymentResponse shown(OnlinePaymentRequest r) {
        return mapper.toCounter(r, r.getKind() == Kind.UPI_QR && !r.getUrl().startsWith("upi://")
                ? razorpay.picture(r.getUrl()) : null);
    }

    private CounterPaymentResponse view(OnlinePaymentRequest r) {
        return mapper.toCounter(r, null);
    }

    private void requireBranch(UUID tenantId, UUID userId, UUID branchId) {
        List<UUID> all = branches.branches(tenantId).stream().map(BranchSummary::id).toList();
        if (!all.contains(branchId) || !branchAccess.usable(tenantId, userId, all).contains(branchId)) {
            throw PaymentErrors.notFound("PAYMENT_BRANCH_NOT_FOUND", "Choose one of the branches you work at.")
                    .setProperty("field", "branchId");
        }
    }

    private OnlinePaymentRequest own(UUID tenantId, UUID id) {
        OnlinePaymentRequest r = tx.execute(s -> requests.findByTenantIdAndId(tenantId, id))
                .orElseThrow(CounterPaymentService::notFound);
        requireBranch(tenantId, TenantContext.userId().orElseThrow(), r.getBranchId());
        return r;
    }

    private OnlinePaymentRequest find(UUID tenantId, UUID id) {
        return tx.execute(s -> requests.findByTenantIdAndId(tenantId, id)).orElseThrow();
    }

    static MarunthagamException notFound() {
        return PaymentErrors.notFound("PAYMENT_REQUEST_NOT_FOUND", "That payment was not found.");
    }
}
