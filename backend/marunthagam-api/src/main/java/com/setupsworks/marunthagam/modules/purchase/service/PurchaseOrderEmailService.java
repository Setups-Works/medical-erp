package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailIdentity;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderEmail;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderEmailsResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseOrderMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderEmailRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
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
    private final PurchaseOrderEmailRepository attempts;
    private final PurchaseOrderMapper mapper;
    private final PartyContact contacts;
    private final EmailSender email;
    private final EmailIdentity identity;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    PurchaseOrderEmailService(PurchaseOrderService orders, PurchaseOrderEmailRepository attempts,
            PurchaseOrderMapper mapper, PartyContact contacts, EmailSender email, EmailIdentity identity, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            PlatformTransactionManager transactions) {
        this.orders = orders;
        this.attempts = attempts;
        this.mapper = mapper;
        this.contacts = contacts;
        this.email = email;
        this.identity = identity;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    public OrderEmailsResponse emails(UUID orderId) {
        OrderDetailResponse order = orders.get(orderId);
        UUID tenantId = TenantContext.requireTenantId();
        return tx.execute(s -> new OrderEmailsResponse(address(tenantId, order), email.enabled(),
                attempts.findNewest(tenantId, orderId, Limit.of(HISTORY)).stream().map(mapper::toEmail).toList()));
    }

    /** Not one transaction: the mail server is not waited for with a database connection held. */
    public OrderEmailsResponse send(UUID orderId) {
        permissions.require("purchase.order.view"); // besides the permission to manage orders: the email shows the order
        OrderDetailResponse order = orders.get(orderId);
        UUID tenantId = TenantContext.requireTenantId();
        if (!"ISSUED".equals(order.status())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_ORDER_NOT_ISSUED",
                    "Only an issued order can be sent to the supplier.");
        }
        String to = tx.execute(s -> address(tenantId, order));
        if (to == null) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_NO_EMAIL",
                    order.supplier().name() + " has no email address. Add it on the supplier's page first.");
        }
        if (!email.enabled()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_EMAIL_OFF",
                    "Email isn't set up on this server yet, so the order can't be sent. Send it on WhatsApp instead.");
        }
        EmailIdentity.Identity from = identity.of(tenantId);
        boolean sent = email.trySend(new OutgoingEmail(to, "Purchase order " + order.docNo(), text(order,
                from.senderName()), from.senderName(), from.replyTo())
                .using("PURCHASE_ORDER", values(order, from.senderName())));
        tx.executeWithoutResult(s -> {
            attempts.save(new PurchaseOrderEmail(tenantId, orderId, to, sent, TenantContext.userId().orElse(null),
                    clock.instant()));
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PURCHASE_ORDER, orderId,
                    (sent ? "Emailed " : "Could not email ") + order.docNo() + " to " + order.supplier().name()));
        });
        if (!sent) {
            throw new MarunthagamException(ErrorKind.PROVIDER_FAILED, "PURCHASE_ORDER_EMAIL_FAILED",
                    "The order could not be emailed. Try again, or send it on WhatsApp.");
        }
        return emails(orderId);
    }

    private String address(UUID tenantId, OrderDetailResponse order) {
        return contacts.find(tenantId, order.supplier().id()).map(PartyContact.Contact::email)
                .filter(e -> !e.isBlank()).orElse(null);
    }

    static String text(OrderDetailResponse o, String business) {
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

    private static String items(OrderDetailResponse o) {
        return o.lines().stream().map(l -> l.lineNo() + ". " + l.itemName() + " - quantity " + plain(l.qty()) + ", rate " + plain(l.rate()))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static java.util.Map<String, String> values(OrderDetailResponse o, String business) {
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
