package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRefundStore;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore.Request;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.CreditNoteCancelled;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.api.SalesBookSource;
import com.setupsworks.marunthagam.security.TenantContext;

/**
 * POS-08: ties a payment Razorpay confirmed to the bill that carries its payment id, whichever of the two is saved first. Always
 * inside the caller's transaction: a bill that uses the same money twice, or money already sent back, is refused with it.
 */
@Service
class GatewayBillLink {

    private final PaymentGatewayRequestStore requests;
    private final PaymentGatewayRefundStore refunds;
    private final SalesBookSource sales;
    private final AuditRecorder audit;
    private final Clock clock;

    GatewayBillLink(PaymentGatewayRequestStore requests, PaymentGatewayRefundStore refunds, SalesBookSource sales,
            AuditRecorder audit, Clock clock) {
        this.requests = requests;
        this.refunds = refunds;
        this.sales = sales;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onSale(SalePosted e) {
        var sale = sales.find(e.tenantId(), e.invoiceId()).orElse(null);
        if (sale == null) {
            return;
        }
        sale.payments().stream().filter(p -> "UPI".equals(p.tender()) && p.reference() != null && p.reference().startsWith("pay_"))
                .map(SalesBookSource.Paid::reference).distinct().sorted().forEach(paymentId -> {
                    requests.serialize(e.tenantId(), paymentId);
                    requests.lockPaid(e.tenantId(), paymentId).ifPresent(r -> bill(e.tenantId(), r, sale));
                });
    }

    /** A request has just been paid: the bill may already be there, saved with the payment id typed by hand. */
    void paid(UUID tenantId, String paymentId) {
        requests.serialize(tenantId, paymentId);
        sales.postedWithUpiReference(tenantId, paymentId).flatMap(id -> sales.find(tenantId, id)).ifPresent(
                sale -> requests.lockPaid(tenantId, paymentId).filter(r -> r.invoiceId() == null)
                        .ifPresent(r -> link(tenantId, r, sale, used(sale, paymentId))));
    }

    /** The cash of a cancelled note goes back to the till in the books; money already sent online can't. */
    @EventListener
    void onNoteCancelled(CreditNoteCancelled e) {
        requests.serialize(e.tenantId(), e.noteId().toString());
        if (refunds.paidOut(e.tenantId(), e.noteId()).signum() > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_REFUND_EXISTS",
                    "Money for this credit note was already sent back online, so it can't be cancelled.");
        }
    }

    private void bill(UUID tenantId, Request r, SalesBookSource.Sale sale) {
        if (sale.invoiceId().equals(r.invoiceId())) {
            return;
        }
        if (r.invoiceId() != null && sales.find(tenantId, r.invoiceId()).isPresent()) {
            throw refused("PAYMENT_REQUEST_ALREADY_USED", "This online payment is already on bill " + r.invoiceNo() + ".");
        }
        if (refunds.of(tenantId, java.util.List.of(r.id())).values().stream().flatMap(java.util.List::stream)
                .anyMatch(PaymentGatewayRefundStore.Refund::live)) {
            throw refused("PAYMENT_REQUEST_REFUNDED", "This online payment was sent back to the customer. Take the money again.");
        }
        BigDecimal used = used(sale, r.paymentId());
        if (used.compareTo(r.amount()) > 0) {
            throw refused("PAYMENT_REQUEST_TOO_SMALL",
                    "Only ₹" + r.amount().setScale(2, java.math.RoundingMode.HALF_UP) + " was paid online with this reference.");
        }
        link(tenantId, r, sale, used);
    }

    private void link(UUID tenantId, Request r, SalesBookSource.Sale sale, BigDecimal used) {
        requests.bill(tenantId, r.id(), sale.invoiceId(), sale.docNo(), used, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_RECEIPT, r.id(),
                "Online payment " + r.paymentId() + " is on bill " + sale.docNo()));
    }

    private static BigDecimal used(SalesBookSource.Sale sale, String paymentId) {
        return sale.payments().stream().filter(p -> "UPI".equals(p.tender()) && paymentId.equals(p.reference()))
                .map(SalesBookSource.Paid::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static MarunthagamException refused(String code, String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, code, message);
    }
}
