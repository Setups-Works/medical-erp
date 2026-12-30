package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.payment.api.OnlineRefundMoved;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRefundStore;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRefundStore.Refund;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore.Request;
import com.setupsworks.marunthagam.modules.returns.api.RefundNotes;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * POS-08: the payments customers made online, and sending them back. Money that is on a bill goes back only against a posted
 * credit note settled by refund; money on no bill (or above what the bill used) goes back by itself. A refund whose answer was
 * never seen stays STARTING and counts as sent until Razorpay says otherwise; no database transaction is open while it is called.
 */
@Service
public class GatewayRefundService {

    public static final String VIEW = "payment.online.view";
    public static final String REFUND = "payment.online.refund";
    private static final int MAX_FAILURE = 200;

    @Schema(name = "OnlineRefundRequest")
    public record Ask(
            @NotNull @Pattern(regexp = "\\d{1,9}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.") String amount,
            @Schema(description = "The posted credit note this pays out; needed for money that is on a bill") UUID creditNoteId,
            @NotBlank(message = "Say why the money goes back.") @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String reason) {
    }

    /** status: STARTING (no answer seen yet), PENDING, PROCESSED or FAILED. */
    @Schema(name = "OnlineRefund")
    public record RefundView(UUID id, String amount, String status, String creditNoteNo, String reason, String providerRefundId,
            String failure, Instant createdAt) {
    }

    /** {@code left} is what may still be paid out online for this note. */
    @Schema(name = "OnlineRefundNote")
    public record NoteView(UUID id, String docNo, LocalDate date, String total, String left) {
    }

    /**
     * {@code refundable} is what can go back without a credit note: money on no bill. {@code notes} (only on one payment) are the
     * credit notes of its bill that can still be paid out.
     */
    @Schema(name = "OnlinePayment")
    public record PaymentView(UUID id, UUID branchId, String branchName, String amount, String status, String paymentId, Instant askedAt,
            Instant paidAt, UUID invoiceId, String invoiceNo, String billed, String refunded, String refundable, List<RefundView> refunds,
            List<NoteView> notes) {
    }

    @Schema(name = "OnlinePaymentPage")
    public record PageView(List<PaymentView> items, int page, int size, long totalItems, int totalPages) {
    }

    private final PaymentGatewayService gateway;
    private final CounterPaymentService payments;
    private final PaymentGatewayRequestStore requests;
    private final PaymentGatewayRefundStore refunds;
    private final RefundNotes notes;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final Clock clock;

    GatewayRefundService(PaymentGatewayService gateway, CounterPaymentService payments, PaymentGatewayRequestStore requests,
            PaymentGatewayRefundStore refunds, RefundNotes notes, BranchDirectory branches, BranchAccess branchAccess,
            PermissionChecker permissions, AuditRecorder audit, ApplicationEventPublisher events, PlatformTransactionManager manager,
            Clock clock) {
        this.gateway = gateway;
        this.payments = payments;
        this.requests = requests;
        this.refunds = refunds;
        this.notes = notes;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    public PageView list(String show, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        if (from != null && to != null && to.isBefore(from)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_DATE_RANGE_INVALID",
                    "The end date is before the start date.").setProperty("field", "to");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> mine = mine(tenantId);
        Collection<UUID> ids = branchId == null ? mine.keySet() : mine.containsKey(branchId) ? List.of(branchId) : List.of();
        return tx.execute(s -> {
            long total = requests.count(tenantId, ids, show, from, to);
            List<Request> rows = requests.page(tenantId, ids, show, from, to, page * size, size);
            var back = refunds.of(tenantId, rows.stream().map(Request::id).toList());
            return new PageView(rows.stream().map(r -> view(r, mine, back.getOrDefault(r.id(), List.of()), List.of())).toList(),
                    page, size, total, (int) ((total + size - 1) / size));
        });
    }

    public PaymentView get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, own(tenantId, id));
    }

    /** Asks Razorpay again, also about a request that was cancelled or ran out: late money is still the customer's. */
    public PaymentView check(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        payments.sync(tenantId, own(tenantId, id));
        for (Refund open : tx.execute(s -> refunds.of(tenantId, List.of(id))).getOrDefault(id, List.of())) {
            if (List.of("STARTING", "PENDING").contains(open.status())) {
                send(tenantId, own(tenantId, id), open, true);
            }
        }
        return detail(tenantId, own(tenantId, id));
    }

    public PaymentView refund(UUID id, Ask in, String key) {
        permissions.require(REFUND);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        Request seen = own(tenantId, id);
        BigDecimal amount = new BigDecimal(in.amount());
        String reason = in.reason().strip();
        gateway.keys(tenantId); // 409 before anything is written
        Refund mine = tx.execute(s -> {
            if (in.creditNoteId() != null) {
                requests.serialize(tenantId, in.creditNoteId().toString());
            }
            Request r = requests.lock(tenantId, id).orElseThrow();
            Refund before = refunds.byKey(tenantId, key).orElse(null);
            if (before != null) {
                if (!before.requestId().equals(id) || before.amount().compareTo(amount) != 0
                        || !java.util.Objects.equals(before.creditNoteId(), in.creditNoteId()) || !before.reason().equals(reason)) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                            "This request was already used for another refund.");
                }
                return null;
            }
            String noteNo = allow(tenantId, r, in.creditNoteId(), amount);
            Refund made = new Refund(Uuids.v7(), id, in.creditNoteId(), noteNo, amount, reason, "STARTING", null, null, clock.instant());
            refunds.start(tenantId, made, key, userId);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ONLINE_REFUND, made.id(),
                    "Asked Razorpay to send back " + amount.toPlainString() + " of payment " + r.paymentId() + ": " + reason));
            return made;
        });
        if (mine != null) {
            send(tenantId, seen, mine, false);
        }
        return detail(tenantId, own(tenantId, id));
    }

    /** Razorpay says this refund moved. One made in Razorpay's own dashboard is not ours and is ignored. */
    void seen(UUID tenantId, String providerId) {
        Refund r = tx.execute(s -> refunds.byProvider(tenantId, providerId)).orElse(null);
        if (r == null) {
            return;
        }
        send(tenantId, tx.execute(s -> requests.find(tenantId, r.requestId())).orElseThrow(), r, true);
    }

    /** What may go back now; returns the note's number. The request and the note are locked by the caller. */
    private String allow(UUID tenantId, Request r, UUID noteId, BigDecimal amount) {
        if (!"PAID".equals(r.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_REQUEST_NOT_PAID", "This was not paid, so nothing can go back.");
        }
        if (amount.compareTo(BigDecimal.ONE) < 0) {
            throw invalid("PAYMENT_REFUND_AMOUNT_TOO_SMALL", "Razorpay sends back ₹1 or more.");
        }
        List<Refund> before = refunds.of(tenantId, List.of(r.id())).getOrDefault(r.id(), List.of());
        if (noteId == null) {
            BigDecimal left = loose(r, before);
            if (amount.compareTo(left) > 0) {
                throw left.signum() == 0 && r.invoiceId() != null
                        ? invalid("PAYMENT_REFUND_NEEDS_RETURN", "This money is on bill " + r.invoiceNo()
                                + ". Post a sales return with a refund first, then send it back here.")
                        : invalid("PAYMENT_REFUND_TOO_MUCH", "Only ₹" + money(left) + " can go back.");
            }
            return null;
        }
        var note = r.invoiceId() == null ? null
                : notes.ofInvoice(tenantId, r.invoiceId()).stream().filter(n -> n.id().equals(noteId)).findFirst().orElse(null);
        if (note == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_REFUND_NOTE_INVALID",
                    "Choose a posted credit note of this bill that is settled by refund.").setProperty("field", "creditNoteId");
        }
        BigDecimal left = billedLeft(r, before).min(note.total().subtract(refunds.paidOut(tenantId, noteId)));
        if (amount.compareTo(left) > 0) {
            throw invalid("PAYMENT_REFUND_TOO_MUCH", "Only ₹" + money(left.max(BigDecimal.ZERO)) + " can go back for this credit note.");
        }
        return note.docNo();
    }

    /**
     * Sends a refund, or reads one back. The refund's own id is both Razorpay's idempotency key and its receipt, so sending an
     * unanswered one again can never pay the customer twice.
     */
    private void send(UUID tenantId, Request r, Refund refund, boolean again) {
        var keys = gateway.keys(tenantId);
        JsonNode answer = null;
        String failure = null;
        boolean asking = false;
        try {
            if (refund.providerId() != null) {
                answer = gateway.http().get().uri("/refunds/{id}", refund.providerId())
                        .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class);
            } else {
                answer = again ? sentBefore(keys, r, refund) : null;
                if (answer == null) {
                    asking = true;
                    answer = gateway.http().post().uri("/payments/{id}/refund", r.paymentId())
                            .headers(h -> {
                                h.setBasicAuth(keys.keyId(), keys.secret());
                                h.set("X-Refund-Idempotency", refund.id().toString());
                            }).contentType(MediaType.APPLICATION_JSON)
                            .body(Map.of("amount", refund.amount().movePointRight(2).longValueExact(), "speed", "normal",
                                    "receipt", refund.id().toString()))
                            .retrieve().body(JsonNode.class);
                }
            }
        } catch (HttpClientErrorException e) {
            // Busy or still working on the same request: not a refusal. A failed read never fails a refund either: it may have
            // been paid, and a refund marked failed could be sent a second time.
            if (!asking || List.of(408, 409, 429).contains(e.getStatusCode().value())) {
                return;
            }
            failure = said(e);
        } catch (RestClientException e) {
            return; // no answer seen: it stays as it is until it is checked again
        }
        String providerId = answer == null ? null : answer.path("id").asString("");
        if (failure == null && (providerId == null || providerId.isEmpty())) {
            return;
        }
        String status = failure != null ? "FAILED" : switch (answer.path("status").asString("")) {
            case "processed" -> "PROCESSED";
            case "failed" -> "FAILED";
            default -> "PENDING";
        };
        String why = "FAILED".equals(status) ? failure == null ? "Razorpay could not send this refund." : failure : null;
        tx.executeWithoutResult(s -> moved(tenantId, r, refund.id(), status, providerId, why));
    }

    private void moved(UUID tenantId, Request r, UUID refundId, String status, String providerId, String why) {
        if (refunds.find(tenantId, refundId, false).map(Refund::creditNoteId).orElse(null) instanceof UUID noteId) {
            requests.serialize(tenantId, noteId.toString());
        }
        Refund now = refunds.find(tenantId, refundId, true).orElseThrow();
        // Processed and failed are final; an older answer never takes a refund back a step.
        if (now.status().equals(status) || "PROCESSED".equals(now.status()) || "FAILED".equals(now.status())) {
            return;
        }
        refunds.move(tenantId, refundId, status, providerId, why, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_REFUND, refundId, switch (status) {
            case "PROCESSED" -> "Razorpay sent back " + now.amount().toPlainString() + " of payment " + r.paymentId();
            case "FAILED" -> "Refund of payment " + r.paymentId() + " failed";
            default -> "Razorpay took the refund of payment " + r.paymentId();
        }));
        boolean wasTaken = "PENDING".equals(now.status());
        boolean failed = "FAILED".equals(status);
        if (now.creditNoteId() != null && wasTaken == failed) {
            UUID branch = notes.ofInvoice(tenantId, r.invoiceId()).stream().filter(n -> n.id().equals(now.creditNoteId()))
                    .map(RefundNotes.Note::branchId).findFirst().orElse(r.branchId());
            events.publishEvent(new OnlineRefundMoved(tenantId, branch, refundId, failed, now.amount(), LocalDate.now(clock),
                    now.creditNoteNo()));
        }
    }

    /** The refund as Razorpay holds it, when an earlier try did arrive; null when it never did. */
    private JsonNode sentBefore(PaymentGatewayService.Keys keys, Request r, Refund refund) {
        JsonNode all = gateway.http().get().uri("/payments/{id}/refunds?count=100", r.paymentId())
                .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class);
        for (JsonNode n : all == null ? List.<JsonNode>of() : all.path("items")) {
            if (refund.id().toString().equals(n.path("receipt").asString(""))) {
                return n;
            }
        }
        return null;
    }

    /** Razorpay's own words ("Your account does not have enough balance…"), which say what to do. */
    private static String said(HttpClientErrorException e) {
        String text = "";
        try {
            JsonNode body = e.getResponseBodyAs(JsonNode.class);
            text = body == null ? "" : body.path("error").path("description").asString("").replaceAll("\\p{Cntrl}", " ").strip();
        } catch (RuntimeException unreadable) {
            // the general sentence below
        }
        return text.isEmpty() ? "Razorpay refused this refund." : text.length() > MAX_FAILURE ? text.substring(0, MAX_FAILURE) : text;
    }

    private static BigDecimal sum(List<Refund> all, boolean withNote) {
        return all.stream().filter(f -> f.live() && (f.creditNoteId() != null) == withNote).map(Refund::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Paid, on no bill, and not sent back yet. */
    private static BigDecimal loose(Request r, List<Refund> all) {
        if (!"PAID".equals(r.status())) {
            return BigDecimal.ZERO;
        }
        BigDecimal billed = r.billed() == null ? BigDecimal.ZERO : r.billed();
        return r.amount().subtract(billed).subtract(sum(all, false)).max(BigDecimal.ZERO);
    }

    private static BigDecimal billedLeft(Request r, List<Refund> all) {
        return r.billed() == null ? BigDecimal.ZERO : r.billed().subtract(sum(all, true)).max(BigDecimal.ZERO);
    }

    private PaymentView detail(UUID tenantId, Request r) {
        return tx.execute(s -> {
            List<Refund> back = refunds.of(tenantId, List.of(r.id())).getOrDefault(r.id(), List.of());
            BigDecimal billedLeft = billedLeft(r, back);
            List<NoteView> open = r.invoiceId() == null ? List.of() : notes.ofInvoice(tenantId, r.invoiceId()).stream()
                    .map(n -> new NoteView(n.id(), n.docNo(), n.date(), money(n.total()),
                            money(billedLeft.min(n.total().subtract(refunds.paidOut(tenantId, n.id()))).max(BigDecimal.ZERO))))
                    .filter(n -> new BigDecimal(n.left()).signum() > 0).toList();
            return view(r, mine(tenantId), back, open);
        });
    }

    private static PaymentView view(Request r, Map<UUID, String> names, List<Refund> back, List<NoteView> open) {
        return new PaymentView(r.id(), r.branchId(), names.get(r.branchId()), money(r.amount()), r.status(), r.paymentId(), r.createdAt(),
                r.paidAt(), r.invoiceId(), r.invoiceNo(), r.billed() == null ? null : money(r.billed()),
                money(sum(back, true).add(sum(back, false))), money(loose(r, back)),
                back.stream().map(f -> new RefundView(f.id(), money(f.amount()), f.status(), f.creditNoteNo(), f.reason(),
                        f.providerId(), f.failure(), f.createdAt())).toList(),
                open);
    }

    private Request own(UUID tenantId, UUID id) {
        return tx.execute(s -> requests.find(tenantId, id)).filter(r -> mine(tenantId).containsKey(r.branchId()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND",
                        "That payment was not found."));
    }

    /** The branches this person works at, by name. */
    private Map<UUID, String> mine(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        var usable = branchAccess.usable(tenantId, TenantContext.userId().orElseThrow(), all.stream().map(BranchSummary::id).toList());
        Map<UUID, String> out = new java.util.LinkedHashMap<>();
        all.stream().filter(b -> usable.contains(b.id())).forEach(b -> out.put(b.id(), b.name()));
        return out;
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message).setProperty("field", "amount");
    }
}
