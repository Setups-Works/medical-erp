package com.setupsworks.marunthagam.modules.party.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalHandler;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asking for a credit-limit override instead of granting it (PLT-19, PTY-34): a counter person whose bill is stopped by the customer's credit limit asks a manager for one bill of up to an amount;
 * the request shows in the approval inbox, and approving it there grants the time-boxed override through {@link CreditOverrideService#grant} as the approver (so {@code credit.override.grant}, the
 * customer's limit and the one-override rule apply), running {@code meno.credit.override-request.hours} from the approval. Rejecting or withdrawing grants nothing. One waiting request per customer.
 */
@Service
public class CreditOverrideRequestService implements ApprovalHandler {

    public static final String TYPE = "CREDIT_OVERRIDE";
    static final String REQUEST = "approval.credit.request";
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    @Schema(name = "CreditOverrideAsk")
    public record Asked(UUID requestId) {
    }

    private final ApprovalGate gate;
    private final CustomerLookup customers;
    private final CreditOverrideService overrides;
    private final CreditOverrideRequestProperties properties;
    private final CreditProperties credit;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    CreditOverrideRequestService(ApprovalGate gate, CustomerLookup customers, CreditOverrideService overrides, CreditOverrideRequestProperties properties, CreditProperties credit, PermissionChecker permissions, AuditRecorder audit) {
        this.audit = audit;
        this.gate = gate;
        this.customers = customers;
        this.overrides = overrides;
        this.properties = properties;
        this.credit = credit;
        this.permissions = permissions;
    }

    @Transactional
    public Asked ask(UUID customerId, String amountText, String noteText) {
        permissions.require(REQUEST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        var customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!customer.active() || customer.merged()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_MERGED", "This customer is inactive or merged.");
        }
        String amountClean = amountText == null ? "" : amountText.strip();
        if (!MONEY.matcher(amountClean).matches() || new BigDecimal(amountClean).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID", "Enter the bill amount you need, above 0, with up to 2 decimals.").setProperty("field", "amount");
        }
        String note = noteText == null || noteText.isBlank() ? null : noteText.strip().replaceAll("\\s+", " ");
        if (note == null || note.length() < 3 || note.length() > 100 || CONTROL.matcher(note).find()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_CREDIT_REASON_INVALID", "Say why, in 3 to 100 characters.").setProperty("field", "note");
        }
        if (gate.pendingFor(TYPE, customerId)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_CREDIT_OVERRIDE_REQUESTED", "A request for this customer is already waiting for a manager.");
        }
        BigDecimal amount = new BigDecimal(amountClean);
        var result = gate.requestFor(TYPE, UUID.randomUUID(), customerId, customer.name(), null, amount, "Credit override of " + amountClean + " for " + customer.name() + ": " + note, userId);
        // After the request: it is made in its own transaction and the audit log is a chain (see ApprovalGate), so no audit entry may come first.
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_CREDIT, customerId, "Asked for a credit override of " + amountClean + " for " + customer.name()));
        return new Asked(result.requestId());
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void approved(Request r) {
        int hours = Math.min(properties.hours(), credit.overrideMaxHours());
        // The database clock is the override rules' clock; a little inside the window keeps the grant under its maximum.
        Instant until = Instant.now().plus(Math.max(1, hours) * 60L - 1, ChronoUnit.MINUTES);
        overrides.grant(r.subjectId(), r.amount().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), until, r.note() == null ? "Approved request: " + r.summary() : "Approved: " + r.note());
    }
}
