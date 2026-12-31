package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;
import com.setupsworks.marunthagam.modules.payment.mapper.AmountText;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentRefundRepository;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentRequestRepository;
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

    private final OnlinePaymentRequestRepository requests;
    private final OnlinePaymentRefundRepository refunds;
    private final SalesBookSource sales;
    private final AuditRecorder audit;
    private final Clock clock;

    GatewayBillLink(OnlinePaymentRequestRepository requests, OnlinePaymentRefundRepository refunds, SalesBookSource sales,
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
                    requests.findPaidForUpdate(e.tenantId(), paymentId).ifPresent(r -> bill(e.tenantId(), r, sale));
                });
    }

    /** A request has just been paid: the bill may already be there, saved with the payment id typed by hand. */
    void paid(UUID tenantId, String paymentId) {
        requests.serialize(tenantId, paymentId);
        sales.postedWithUpiReference(tenantId, paymentId).flatMap(id -> sales.find(tenantId, id)).ifPresent(
                sale -> requests.findPaidForUpdate(tenantId, paymentId).filter(r -> r.getInvoiceId() == null)
                        .ifPresent(r -> link(tenantId, r, sale, used(sale, paymentId))));
    }

    /** The cash of a cancelled note goes back to the till in the books; money already sent online can't. */
    @EventListener
    void onNoteCancelled(CreditNoteCancelled e) {
        requests.serialize(e.tenantId(), e.noteId().toString());
        if (refunds.sumPaidOut(e.tenantId(), e.noteId()).signum() > 0) {
            throw PaymentErrors.conflict("PAYMENT_REFUND_EXISTS",
                    "Money for this credit note was already sent back online, so it can't be cancelled.");
        }
    }

    private void bill(UUID tenantId, OnlinePaymentRequest r, SalesBookSource.Sale sale) {
        if (sale.invoiceId().equals(r.getInvoiceId())) {
            return;
        }
        if (r.getInvoiceId() != null && sales.find(tenantId, r.getInvoiceId()).isPresent()) {
            throw PaymentErrors.conflict("PAYMENT_REQUEST_ALREADY_USED", "This online payment is already on bill " + r.getInvoiceNo() + ".");
        }
        if (refunds.findByTenantIdAndRequestIdInOrderByCreatedAtAscIdAsc(tenantId, List.of(r.getId())).stream()
                .anyMatch(OnlinePaymentRefund::isLive)) {
            throw PaymentErrors.conflict("PAYMENT_REQUEST_REFUNDED", "This online payment was sent back to the customer. Take the money again.");
        }
        BigDecimal used = used(sale, r.getPaymentId());
        if (used.compareTo(r.getAmount()) > 0) {
            throw PaymentErrors.conflict("PAYMENT_REQUEST_TOO_SMALL",
                    "Only ₹" + AmountText.two(r.getAmount()) + " was paid online with this reference.");
        }
        link(tenantId, r, sale, used);
    }

    private void link(UUID tenantId, OnlinePaymentRequest r, SalesBookSource.Sale sale, BigDecimal used) {
        r.billed(sale.invoiceId(), sale.docNo(), used, TenantContext.userId().orElse(null), clock.instant());
        requests.saveAndFlush(r);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_RECEIPT, r.getId(),
                "Online payment " + r.getPaymentId() + " is on bill " + sale.docNo()));
    }

    private static BigDecimal used(SalesBookSource.Sale sale, String paymentId) {
        return sale.payments().stream().filter(p -> "UPI".equals(p.tender()) && paymentId.equals(p.reference()))
                .map(SalesBookSource.Paid::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
