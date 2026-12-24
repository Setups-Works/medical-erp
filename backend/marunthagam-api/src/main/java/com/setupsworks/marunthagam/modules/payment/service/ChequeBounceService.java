package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.payment.api.ChequeBounced;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeBounceStore;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeBounceStore.Bounce;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cheque bounce (ACC-14): a customer's cheque comes back unpaid. In one transaction the receipt is reversed (the invoices
 * open again, the voucher is mirrored: {@link CustomerReceiptService#reverse}), the bounce is recorded with the bank's reason
 * and an optional bank charge, the charge is billed to the customer as a voucher while {@code payment.bounce_charge_enabled}
 * is on (a rule awaiting a CA, confidence C), and the people who manage receipts are told. A customer with
 * {@code payment.bounce_flag_after} bounces or more is flagged. A bounce is immutable.
 */
@Service
public class ChequeBounceService {

    static final int NOTE_MAX = 200;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^[0-9]{1,8}(\\.[0-9]{1,2})?$");

    public record ReasonOption(String code, String label) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "ChequeBounceOptions")
    public record Options(List<ReasonOption> reasons, boolean chargeEnabled, int flagAfter) {
    }

    public record BounceView(UUID id, UUID receiptId, String receiptDocNo, UUID customerId, String customerName,
            String chequeNo, String chequeBank, LocalDate chequeDate, String amount, LocalDate bouncedOn,
            String reasonCode, String reasonLabel, String note, String charge, boolean chargeBilled, Instant createdAt) {
    }

    /** One customer's bounces, newest first, and whether the customer is flagged. */
    public record CustomerBounces(UUID customerId, String customerName, int count, boolean flagged, List<BounceView> items) {
    }

    public record BounceCommand(LocalDate bouncedOn, String reasonCode, String note, String charge) {
    }

    private final ChequeBounceStore store;
    private final CustomerReceiptStore receipts;
    private final CustomerReceiptService receiptService;
    private final CustomerTerms customers;
    private final SettingsFacade settings;
    private final AlertRecipients recipients;
    private final InAppNotifier notifier;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ChequeBounceService(ChequeBounceStore store, CustomerReceiptStore receipts, CustomerReceiptService receiptService,
            CustomerTerms customers, SettingsFacade settings, AlertRecipients recipients, InAppNotifier notifier,
            PermissionChecker permissions, AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.receipts = receipts;
        this.receiptService = receiptService;
        this.customers = customers;
        this.settings = settings;
        this.recipients = recipients;
        this.notifier = notifier;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        requireAny();
        return new Options(store.reasons().stream().map(r -> new ReasonOption(r.code(), r.label())).toList(),
                settings.flag("payment.bounce_charge_enabled"), settings.number("payment.bounce_flag_after"));
    }

    /** The bounce of one receipt; 404 RECEIPT_NOT_FOUND for another business's receipt, 404 BOUNCE_NOT_FOUND when it did not bounce. */
    @Transactional(readOnly = true)
    public BounceView get(UUID receiptId) {
        requireAny();
        UUID tenantId = TenantContext.requireTenantId();
        Header h = receipts.find(tenantId, receiptId, false).orElseThrow(ChequeBounceService::receiptNotFound);
        Bounce b = store.findByReceipt(tenantId, receiptId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "BOUNCE_NOT_FOUND", "This cheque has not been marked as bounced."));
        return view(tenantId, h, b, reasonLabels());
    }

    /** The bounces of one customer (or of everyone when no customer is named), newest first. */
    @Transactional(readOnly = true)
    public CustomerBounces list(UUID customerId) {
        requireAny();
        UUID tenantId = TenantContext.requireTenantId();
        String name = null;
        if (customerId != null) {
            name = customers.find(tenantId, customerId).map(CustomerTerms.Terms::name).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "BOUNCE_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        }
        Map<String, String> labels = reasonLabels();
        List<BounceView> items = store.list(tenantId, customerId, 200).stream()
                .map(b -> view(tenantId, receipts.find(tenantId, b.receiptId(), false).orElseThrow(), b, labels)).toList();
        int count = customerId == null ? items.size() : store.countFor(tenantId, customerId);
        return new CustomerBounces(customerId, name, count, customerId != null && count >= settings.number("payment.bounce_flag_after"), items);
    }

    @Transactional
    public BounceView bounce(UUID receiptId, long version, BounceCommand cmd) {
        permissions.require(CustomerReceiptService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        Header h = receipts.find(tenantId, receiptId, false).orElseThrow(ChequeBounceService::receiptNotFound);
        if (h.chequeNo() == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "BOUNCE_NOT_A_CHEQUE", "Only a cheque can bounce. This receipt was not paid by cheque.");
        }
        if (store.findByReceipt(tenantId, receiptId).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "BOUNCE_ALREADY_RECORDED", "This cheque has already been marked as bounced.");
        }
        if ("REVERSED".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RECEIPT_STATE_INVALID", "This receipt has already been reversed.");
        }
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        if (cmd.bouncedOn() == null || cmd.bouncedOn().isAfter(today) || cmd.bouncedOn().isBefore(h.receiptDate())) {
            throw bad("bouncedOn", "BOUNCE_DATE_INVALID", "Choose a day between the receipt date and today.");
        }
        Map<String, String> labels = reasonLabels();
        String reason = cmd.reasonCode() == null ? "" : cmd.reasonCode().trim();
        if (!labels.containsKey(reason)) {
            throw bad("reasonCode", "BOUNCE_REASON_INVALID", "Choose the reason the bank gave.");
        }
        String note = PaymentRules.tidy(cmd.note());
        if (note != null && (note.length() > NOTE_MAX || PaymentRules.hasControl(note))) {
            throw bad("note", "SIZE", "Write a note of up to " + NOTE_MAX + " characters.");
        }
        BigDecimal charge = BigDecimal.ZERO;
        if (cmd.charge() != null && !cmd.charge().isBlank()) {
            if (!MONEY.matcher(cmd.charge().trim()).matches()) {
                throw bad("charge", "BOUNCE_CHARGE_INVALID", "Use an amount with up to 2 decimals, like 250.00.");
            }
            charge = new BigDecimal(cmd.charge().trim());
        }
        boolean billCharge = charge.signum() > 0;
        if (billCharge && !settings.flag("payment.bounce_charge_enabled")) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "BOUNCE_CHARGE_OFF",
                    "Billing the bank charge to a customer is switched off. Turn it on in Settings first.").setProperty("field", "charge");
        }
        // Reverses the receipt (checks the version, mirrors the voucher, opens the invoices again).
        receiptService.reverse(receiptId, version, "Cheque bounced: " + labels.get(reason));
        Bounce b = new Bounce(Uuids.v7(), h.branchId(), receiptId, h.customerId(), cmd.bouncedOn(), reason, note, charge, clock.instant());
        store.insert(tenantId, b, userId, clock.instant());
        String customerName = customers.find(tenantId, h.customerId()).map(CustomerTerms.Terms::name).orElse("the customer");
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE_BOUNCE, b.id(),
                "Cheque " + h.chequeNo() + " of receipt " + h.docNo() + " bounced")
                .after(Map.of("receipt", h.docNo(), "reason", reason, "charge", charge.toPlainString())));
        if (billCharge) {
            events.publishEvent(new ChequeBounced(tenantId, h.branchId(), b.id(), h.docNo(), h.customerId(), customerName, cmd.bouncedOn(), charge));
        }
        int count = store.countFor(tenantId, h.customerId());
        boolean flagged = count >= settings.number("payment.bounce_flag_after");
        for (UUID person : recipients.holdersOf(tenantId, CustomerReceiptService.MANAGE)) {
            notifier.notify(person, new InAppNotifier.Notice("CHEQUE_BOUNCED", InAppNotifier.Severity.WARNING,
                    "Cheque bounced: " + customerName,
                    "Receipt " + h.docNo() + " was reversed." + (flagged ? " " + count + " bounced cheques: ask this customer for cash." : ""),
                    "/finance/receipts/bounce/?id=" + receiptId));
        }
        return view(tenantId, receipts.find(tenantId, receiptId, false).orElseThrow(), b, labels);
    }

    private BounceView view(UUID tenantId, Header h, Bounce b, Map<String, String> labels) {
        String name = customers.find(tenantId, b.customerId()).map(CustomerTerms.Terms::name).orElse(null);
        boolean billed = b.charge().signum() > 0;
        return new BounceView(b.id(), b.receiptId(), h.docNo(), b.customerId(), name, h.chequeNo(), h.chequeBank(), h.chequeDate(),
                h.amount().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), b.bouncedOn(), b.reasonCode(),
                labels.getOrDefault(b.reasonCode(), b.reasonCode()), b.note(), b.charge().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                billed, b.createdAt());
    }

    private Map<String, String> reasonLabels() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        store.reasons().forEach(r -> m.put(r.code(), r.label()));
        return m;
    }

    private void requireAny() {
        if (!permissions.has(CustomerReceiptService.VIEW) && !permissions.has(CustomerReceiptService.MANAGE)) {
            permissions.require(CustomerReceiptService.VIEW);
        }
    }

    private static MarunthagamException receiptNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "RECEIPT_NOT_FOUND", "This receipt doesn't exist.");
    }

    private static MarunthagamException bad(String field, String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", "Some request values are not valid.")
                .setProperty("errors", List.of(Map.of("field", field, "code", code, "message", message)));
    }
}
