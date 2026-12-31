package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.modules.notification.api.EmailIdentity;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderEmailStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderEmailStore.OrderEmail;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.OrderDetail;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Emails an issued purchase order to its supplier (PUR-01). Only to the email on the supplier's primary contact, never
 * to an address from the request. Every attempt is kept: a mail server that refuses it is a FAILED row and an error,
 * never a pretended success. The order itself does not change, so no version is asked.
 */
@Service
public class PurchaseOrderEmailService {

    private static final int HISTORY = 20;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

    private final PurchaseOrderService orders;
    private final PurchaseOrderEmailStore store;
    private final PartyContact contacts;
    private final EmailSender email;
    private final EmailIdentity identity;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    PurchaseOrderEmailService(PurchaseOrderService orders, PurchaseOrderEmailStore store, PartyContact contacts,
            EmailSender email, EmailIdentity identity, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            PlatformTransactionManager transactions) {
        this.orders = orders;
        this.store = store;
        this.contacts = contacts;
        this.email = email;
        this.identity = identity;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    /** {@code supplierEmail} null: the supplier has none. {@code emailReady} false: no mail server is set up. */
    public record OrderEmails(String supplierEmail, boolean emailReady, List<OrderEmail> sent) {
    }

    public OrderEmails emails(UUID orderId) {
        OrderDetail order = orders.get(orderId);
        UUID tenantId = TenantContext.requireTenantId();
        return tx.execute(s -> new OrderEmails(address(tenantId, order), email.enabled(),
                store.of(tenantId, orderId, HISTORY)));
    }

    /** Not one transaction: the mail server is not waited for with a database connection held. */
    public OrderEmails send(UUID orderId) {
        permissions.require(PurchaseOrderService.MANAGE);
        OrderDetail order = orders.get(orderId);
        UUID tenantId = TenantContext.requireTenantId();
        if (!"ISSUED".equals(order.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_ORDER_NOT_ISSUED",
                    "Only an issued order can be sent to the supplier.");
        }
        String to = tx.execute(s -> address(tenantId, order));
        if (to == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_NO_EMAIL",
                    order.supplier().name() + " has no email address. Add it on the supplier's page first.");
        }
        if (!email.enabled()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_EMAIL_OFF",
                    "Email isn't set up on this server yet, so the order can't be sent. Send it on WhatsApp instead.");
        }
        EmailIdentity.Identity from = identity.of(tenantId);
        boolean sent = email.trySend(new OutgoingEmail(to, "Purchase order " + order.docNo(), text(order,
                from.senderName()), from.senderName(), from.replyTo())
                .using("PURCHASE_ORDER", values(order, from.senderName())));
        tx.executeWithoutResult(s -> {
            store.insert(tenantId, orderId, to, sent ? "SENT" : "FAILED", clock.instant(),
                    TenantContext.userId().orElse(null));
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PURCHASE_ORDER, orderId,
                    (sent ? "Emailed " : "Could not email ") + order.docNo() + " to " + order.supplier().name()));
        });
        if (!sent) {
            throw new MarunthagamException(HttpStatus.BAD_GATEWAY, "PURCHASE_ORDER_EMAIL_FAILED",
                    "The order could not be emailed. Try again, or send it on WhatsApp.");
        }
        return emails(orderId);
    }

    private String address(UUID tenantId, OrderDetail order) {
        return contacts.find(tenantId, order.supplier().id()).map(PartyContact.Contact::email)
                .filter(e -> !e.isBlank()).orElse(null);
    }

    static String text(OrderDetail o, String business) {
        StringBuilder t = new StringBuilder("Dear ").append(o.supplier().name()).append(",\n\n")
                .append("Please supply the following").append(business == null ? "" : " to " + business)
                .append(" (").append(o.branchName()).append(").\n\n")
                .append("Purchase order: ").append(o.docNo()).append("\nDate: ").append(DAY.format(o.docDate()));
        if (o.expectedDate() != null) {
            t.append("\nNeeded by: ").append(DAY.format(o.expectedDate()));
        }
        t.append("\n\n");
        t.append(items(o)).append("\n\nRates are expected rates before GST.\n");
        if (o.notes() != null) {
            t.append("\nNote: ").append(o.notes()).append("\n");
        }
        return t.append("\nThank you.").append(business == null ? "" : "\n" + business).toString();
    }

    private static String items(OrderDetail o) {
        return o.lines().stream().map(l -> l.lineNo() + ". " + l.itemName() + " - quantity " + plain(l.qty()) + ", rate " + plain(l.rate()))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static java.util.Map<String, String> values(OrderDetail o, String business) {
        return EmailSender.values("supplier", o.supplier().name(), "deliverTo",
                business == null ? o.branchName() : business + " (" + o.branchName() + ")", "business", business,
                "orderNo", o.docNo(), "date", DAY.format(o.docDate()),
                "neededBy", o.expectedDate() == null ? null : DAY.format(o.expectedDate()), "items", items(o), "note", o.notes());
    }

    /** "10.000" reads as 10, "12.5000" as 12.50. */
    private static String plain(String decimal) {
        java.math.BigDecimal v = new java.math.BigDecimal(decimal).stripTrailingZeros();
        return v.scale() <= 0 ? v.toBigInteger().toString() : v.setScale(Math.max(2, v.scale())).toPlainString();
    }
}
