package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Invoice;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Payment;
import com.setupsworks.marunthagam.modules.subscription.repository.PaymentLinkStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PaymentLinkStore.Link;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Online payment of Marunthagam's invoices (ADM-10). Money is recorded only from what the provider itself answers when a
 * link is read back, so the webhook, the scheduled check and the "check payment" button share one path. A payment id
 * is recorded once, however often it is seen. Runs in the system scope; a business's calls are limited to its token's
 * tenant.
 */
@Service
public class OnlinePaymentService {

    public static final String PAY = "subscription.billing.pay";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Logger log = LoggerFactory.getLogger(OnlinePaymentService.class);

    @Schema(name = "PaymentLink")
    public record PaymentLink(String url) {
    }

    private final BillingGateway gateway;
    private final BillingGatewayProperties properties;
    private final LicenseInvoiceStore invoices;
    private final PaymentLinkStore links;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    OnlinePaymentService(BillingGateway gateway, BillingGatewayProperties properties, LicenseInvoiceStore invoices,
            PaymentLinkStore links, PermissionChecker permissions, AuditRecorder audit,
            PlatformTransactionManager manager, Clock clock) {
        this.gateway = gateway;
        this.properties = properties;
        this.invoices = invoices;
        this.links = links;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
    }

    /** The open link for an invoice, making one for what is still due. Asking twice gives the same link. */
    public PaymentLink payLink(UUID invoiceId) {
        permissions.require(PAY);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        requireEnabled();
        return TenantContext.callAsSystem(() -> {
            own(invoiceId, tenantId);
            links.openByInvoice(invoiceId).ifPresent(this::sync);
            // The invoice stays locked while the provider answers, so two clicks cannot make two links.
            return tx.execute(s -> {
                invoices.lockInvoice(invoiceId);
                Invoice invoice = own(invoiceId, tenantId);
                BigDecimal due = due(invoice);
                if (due.signum() <= 0) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_INVOICE_NOT_PAYABLE",
                            "Nothing is due on this invoice.");
                }
                var open = links.openByInvoice(invoiceId).orElse(null);
                if (open != null) {
                    if (open.amount().compareTo(due) == 0) {
                        return new PaymentLink(open.url());
                    }
                    // Part of the invoice was paid another way: the old amount must stop being payable.
                    gateway.cancel(open.providerLinkId());
                    links.checked(open.id(), "CANCELLED", clock.instant());
                }
                UUID id = Uuids.v7();
                var made = gateway.create(id, due, "Marunthagam invoice " + invoice.number());
                links.insert(new Link(id, invoiceId, tenantId, made.linkId(), made.url(), due, made.status()), userId,
                        clock.instant());
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUBSCRIPTION_PAYMENT, id,
                        "Created a payment link for " + invoice.number()));
                return new PaymentLink(made.url());
            });
        });
    }

    /** Asks the provider about this invoice's open link now, for when the webhook is late. */
    public void check(UUID invoiceId) {
        permissions.require(PAY);
        UUID tenantId = TenantContext.requireTenantId();
        requireEnabled();
        TenantContext.runAsSystem(() -> {
            own(invoiceId, tenantId);
            links.openByInvoice(invoiceId).ifPresent(this::sync);
        });
    }

    /** A signed provider event. The body only says which link to read back. */
    public void webhook(byte[] body, String signature, String linkId) {
        requireSignature(body, signature);
        TenantContext.runAsSystem(() -> links.byProviderLink(linkId).ifPresent(this::sync));
    }

    public void requireSignature(byte[] body, String signature) {
        if (!gateway.signed(body, signature)) {
            throw new MarunthagamException(HttpStatus.UNAUTHORIZED, "SUBSCRIPTION_WEBHOOK_SIGNATURE",
                    "The message signature is not valid.");
        }
    }

    /** Scheduled reconciliation: every open link is read back, so a lost webhook loses no payment. */
    void reconcile() {
        if (!properties.enabled()) {
            return;
        }
        TenantContext.runAsSystem(() -> {
            for (Link link : links.openToCheck(properties.reconcileBatch())) {
                try {
                    sync(link);
                } catch (RuntimeException e) {
                    log.warn("Couldn't check payment link {}", link.id(), e);
                }
            }
        });
    }

    private void sync(Link link) {
        var seen = gateway.fetch(link.providerLinkId());
        boolean stale = Boolean.TRUE.equals(tx.execute(s -> {
            invoices.lockInvoice(link.invoiceId());
            Invoice invoice = invoices.find(link.invoiceId()).orElseThrow();
            for (var paid : seen.payments()) {
                record(link, invoice, paid);
            }
            links.checked(link.id(), seen.status(), clock.instant());
            return "CREATED".equals(seen.status()) && due(invoice).compareTo(link.amount()) != 0;
        }));
        if (stale) {
            gateway.cancel(link.providerLinkId());
            tx.executeWithoutResult(s -> links.checked(link.id(), "CANCELLED", clock.instant()));
        }
    }

    // ponytail: money is recorded as received even if it is more than is due; Marunthagam staff refund it by hand.
    private void record(Link link, Invoice invoice, BillingGateway.Paid paid) {
        UUID key = UUID.nameUUIDFromBytes(("razorpay:" + paid.paymentId()).getBytes(StandardCharsets.UTF_8));
        if (invoices.paymentByKey(key).isPresent()) {
            return;
        }
        var payment = new Payment(Uuids.v7(), link.invoiceId(), LocalDate.ofInstant(paid.at(), INDIA), paid.amount(),
                paid.paymentId());
        invoices.insertPayment(payment, link.tenantId(), key, null, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUBSCRIPTION_PAYMENT, payment.id(),
                "Online payment of " + paid.amount().toPlainString() + " received on " + invoice.number())
                .by(link.tenantId(), null));
    }

    private Invoice own(UUID invoiceId, UUID tenantId) {
        return invoices.find(invoiceId).filter(i -> tenantId.equals(i.tenantId())).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "SUBSCRIPTION_INVOICE_NOT_FOUND",
                        "That invoice was not found."));
    }

    private BigDecimal due(Invoice invoice) {
        boolean payable = "INVOICE".equals(invoice.kind()) && invoices.creditFor(invoice.id()).isEmpty();
        return payable ? invoice.total().subtract(invoices.paid(invoice.id())) : BigDecimal.ZERO;
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_ONLINE_PAYMENT_OFF",
                    "Online payment is not switched on. Pay Marunthagam as before.");
        }
    }
}
