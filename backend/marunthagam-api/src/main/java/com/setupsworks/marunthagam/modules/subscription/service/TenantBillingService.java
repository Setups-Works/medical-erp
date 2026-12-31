package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Invoice;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseInvoiceStore.Payment;
import com.setupsworks.marunthagam.modules.subscription.repository.PaymentLinkStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.PlatformAccess;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Marunthagam's bills to a business and what has been paid (ADM-10). */
@Service
public class TenantBillingService {

    public static final String VIEW = "subscription.billing.view";

    /** {@code status}: PAID, DUE, CREDITED (reversed by a credit note) or CREDIT_NOTE. */
    @Schema(name = "TenantBill")
    public record Bill(Invoice invoice, @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal paid,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal due, String status,
            List<Payment> payments, String payUrl) {
    }

    @Schema(name = "TenantBills")
    public record Bills(List<Bill> items, boolean onlinePayment, boolean testMode) {
    }

    private final LicenseInvoiceStore invoices;
    private final PermissionChecker permissions;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final Clock clock;
    private final PaymentLinkStore links;
    private final BillingGatewayProperties gateway;

    TenantBillingService(LicenseInvoiceStore invoices, PermissionChecker permissions, PlatformAccess access,
            PlatformChangeLog changes, Clock clock, PaymentLinkStore links, BillingGatewayProperties gateway) {
        this.invoices = invoices;
        this.permissions = permissions;
        this.access = access;
        this.changes = changes;
        this.clock = clock;
        this.links = links;
        this.gateway = gateway;
    }

    @Transactional(readOnly = true)
    public Bills bills() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Invoice> all = invoices.byTenant(tenantId);
        List<Payment> payments = invoices.payments(tenantId);
        List<UUID> credited = all.stream().map(Invoice::originalId).filter(java.util.Objects::nonNull).toList();
        var open = links.openByTenant(tenantId);
        return new Bills(all.stream().map(i -> {
            List<Payment> mine = payments.stream().filter(p -> p.invoiceId().equals(i.id())).toList();
            BigDecimal paid = mine.stream().map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean note = "CREDIT_NOTE".equals(i.kind());
            BigDecimal due = note || credited.contains(i.id()) ? BigDecimal.ZERO : i.total().subtract(paid);
            String status = note ? "CREDIT_NOTE" : credited.contains(i.id()) ? "CREDITED" : due.signum() > 0 ? "DUE" : "PAID";
            String payUrl = "DUE".equals(status) ? open.stream().filter(l -> l.invoiceId().equals(i.id()))
                    .map(PaymentLinkStore.Link::url).findFirst().orElse(null) : null;
            return new Bill(i, paid, due, status, mine, payUrl);
        }).toList(), gateway.enabled(), gateway.testMode());
    }

    /** Marunthagam staff record money received. A repeated key returns the first answer. */
    @Transactional
    public Payment record(UUID invoiceId, LocalDate paidOn, BigDecimal amount, String reference, UUID key) {
        access.require(LicenseInvoiceService.BILLING);
        var earlier = invoices.paymentByKey(key);
        if (earlier.isPresent()) {
            return earlier.get();
        }
        invoices.lockInvoice(invoiceId);
        Invoice invoice = invoices.find(invoiceId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SUBSCRIPTION_INVOICE_NOT_FOUND", "That invoice was not found."));
        if (!"INVOICE".equals(invoice.kind()) || invoices.creditFor(invoiceId).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_INVOICE_NOT_PAYABLE",
                    "A credit note or a reversed invoice takes no payment.");
        }
        BigDecimal due = invoice.total().subtract(invoices.paid(invoiceId));
        if (amount.signum() <= 0 || amount.scale() > 2 || amount.compareTo(due) > 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SUBSCRIPTION_PAYMENT_AMOUNT",
                    "Enter an amount above zero and not more than what is due.");
        }
        if (paidOn.isAfter(LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata"))))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SUBSCRIPTION_PAYMENT_DATE",
                    "The payment date cannot be in the future.");
        }
        UUID staff = access.requireUserId();
        var payment = new Payment(Uuids.v7(), invoiceId, paidOn, amount, reference.trim());
        invoices.insertPayment(payment, invoice.tenantId(), key, staff, clock.instant());
        changes.record("INVOICE_PAYMENT_RECORDED", staff.toString(),
                "Payment of " + amount.toPlainString() + " recorded on " + invoice.number());
        return payment;
    }
}
