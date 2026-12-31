package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.payment.api.ChequeBounced;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeBounce;
import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceipt;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentRules;
import com.setupsworks.marunthagam.modules.payment.dto.request.ChequeBounceRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBounceOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBounceResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerBouncesResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.ChequeBounceMapper;
import com.setupsworks.marunthagam.modules.payment.repository.ChequeBounceRepository;
import com.setupsworks.marunthagam.modules.payment.repository.CustomerReceiptRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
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

    private static final int NOTE_MAX = 200;
    private static final Limit LIST = Limit.of(200);
    private static final String REASONS = "cheque_bounce_reason";
    private static final String CHARGE_ENABLED = "payment.bounce_charge_enabled";
    private static final String FLAG_AFTER = "payment.bounce_flag_after";

    private final ChequeBounceRepository bounces;
    private final CustomerReceiptRepository receipts;
    private final CustomerReceiptService receiptService;
    private final ChequeBounceMapper mapper;
    private final SettlementForm form;
    private final CustomerTerms customers;
    private final LookupLists lists;
    private final SettingsFacade settings;
    private final AlertRecipients recipients;
    private final InAppNotifier notifier;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ChequeBounceService(ChequeBounceRepository bounces, CustomerReceiptRepository receipts,
            CustomerReceiptService receiptService, ChequeBounceMapper mapper, SettlementForm form,
            CustomerTerms customers, LookupLists lists, SettingsFacade settings, AlertRecipients recipients,
            InAppNotifier notifier, AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.bounces = bounces;
        this.receipts = receipts;
        this.receiptService = receiptService;
        this.mapper = mapper;
        this.form = form;
        this.customers = customers;
        this.lists = lists;
        this.settings = settings;
        this.recipients = recipients;
        this.notifier = notifier;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ChequeBounceOptionsResponse options() {
        return new ChequeBounceOptionsResponse(lists.options(REASONS).stream().map(mapper::toReason).toList(),
                settings.flag(CHARGE_ENABLED), settings.number(FLAG_AFTER));
    }

    /** The bounce of one receipt; 404 RECEIPT_NOT_FOUND for another business's receipt, 404 BOUNCE_NOT_FOUND when it did not bounce. */
    @Transactional(readOnly = true)
    public ChequeBounceResponse get(UUID receiptId) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerReceipt receipt = receipts.findByTenantIdAndId(tenantId, receiptId)
                .orElseThrow(CustomerReceiptService::notFound);
        ChequeBounce bounce = bounces.findByTenantIdAndReceiptId(tenantId, receiptId).orElseThrow(() ->
                PaymentErrors.notFound("BOUNCE_NOT_FOUND", "This cheque has not been marked as bounced."));
        return response(bounce, receipt, customerName(tenantId, bounce.getCustomerId()), reasonLabels());
    }

    /** The bounces of one customer (or of everyone when no customer is named), newest first. */
    @Transactional(readOnly = true)
    public CustomerBouncesResponse list(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = customerId == null ? null : customers.find(tenantId, customerId).map(CustomerTerms.Terms::name)
                .orElseThrow(() -> PaymentErrors.notFound("BOUNCE_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        List<ChequeBounce> found = customerId == null
                ? bounces.findByTenantIdOrderByBouncedOnDescIdDesc(tenantId, LIST)
                : bounces.findByTenantIdAndCustomerIdOrderByBouncedOnDescIdDesc(tenantId, customerId, LIST);
        Map<UUID, CustomerReceipt> bounced = receipts.findByTenantIdAndIdIn(tenantId,
                found.stream().map(ChequeBounce::getReceiptId).toList()).stream()
                .collect(Collectors.toMap(CustomerReceipt::getId, Function.identity()));
        Map<String, String> labels = reasonLabels();
        List<ChequeBounceResponse> items = found.stream().map(b -> response(b, bounced.get(b.getReceiptId()),
                customerName(tenantId, b.getCustomerId()), labels)).toList();
        int count = customerId == null ? items.size() : bounces.countByTenantIdAndCustomerId(tenantId, customerId);
        return new CustomerBouncesResponse(customerId, name, count, customerId != null && flagged(count), items);
    }

    @Transactional
    public ChequeBounceResponse bounce(UUID receiptId, long version, ChequeBounceRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new IllegalStateException("No signed-in person"));
        CustomerReceipt receipt = receipts.findForUpdate(tenantId, receiptId)
                .orElseThrow(CustomerReceiptService::notFound);
        if (receipt.getCheque() == null) {
            throw PaymentErrors.refused("BOUNCE_NOT_A_CHEQUE",
                    "Only a cheque can bounce. This receipt was not paid by cheque.");
        }
        if (bounces.findByTenantIdAndReceiptId(tenantId, receiptId).isPresent()) {
            throw PaymentErrors.conflict("BOUNCE_ALREADY_RECORDED", "This cheque has already been marked as bounced.");
        }
        if (receipt.isReversed()) {
            throw PaymentErrors.conflict("RECEIPT_STATE_INVALID", "This receipt has already been reversed.");
        }
        if (r.bouncedOn().isAfter(form.today()) || r.bouncedOn().isBefore(receipt.getDocDate())) {
            throw invalid("bouncedOn", "BOUNCE_DATE_INVALID", "Choose a day between the receipt date and today.");
        }
        Map<String, String> labels = reasonLabels();
        String reason = r.reasonCode().trim();
        if (!labels.containsKey(reason)) {
            throw invalid("reasonCode", "BOUNCE_REASON_INVALID", "Choose the reason the bank gave.");
        }
        String note = PaymentRules.tidy(r.note());
        if (note != null && (note.length() > NOTE_MAX || PaymentRules.hasControl(note))) {
            throw invalid("note", "SIZE", "Write a note of up to " + NOTE_MAX + " characters.");
        }
        BigDecimal charge = r.charge() == null ? BigDecimal.ZERO : new BigDecimal(r.charge());
        if (charge.signum() > 0 && !settings.flag(CHARGE_ENABLED)) {
            throw PaymentErrors.refused("BOUNCE_CHARGE_OFF",
                    "Billing the bank charge to a customer is switched off. Turn it on in Settings first.")
                    .setProperty("field", "charge");
        }
        // Reverses the receipt (checks the version, mirrors the voucher, opens the invoices again).
        receiptService.reverse(receiptId, version, "Cheque bounced: " + labels.get(reason));
        ChequeBounce bounce = bounces.saveAndFlush(
                new ChequeBounce(receipt, r.bouncedOn(), reason, note, charge, userId, clock.instant()));
        String customerName = customerName(tenantId, receipt.getPartyId());
        String who = customerName == null ? "the customer" : customerName;
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CHEQUE_BOUNCE, bounce.getId(),
                "Cheque " + receipt.getCheque().chequeNo() + " of receipt " + receipt.getDocNo() + " bounced")
                .after(Map.of("receipt", receipt.getDocNo(), "reason", reason, "charge", charge.toPlainString())));
        if (bounce.isChargeBilled()) {
            events.publishEvent(new ChequeBounced(tenantId, receipt.getBranchId(), bounce.getId(), receipt.getDocNo(),
                    receipt.getPartyId(), who, r.bouncedOn(), charge));
        }
        int count = bounces.countByTenantIdAndCustomerId(tenantId, receipt.getPartyId());
        String advice = flagged(count) ? " " + count + " bounced cheques: ask this customer for cash." : "";
        for (UUID person : recipients.holdersOf(tenantId, CustomerReceiptService.MANAGE)) {
            notifier.notify(person, new InAppNotifier.Notice("CHEQUE_BOUNCED", InAppNotifier.Severity.WARNING,
                    "Cheque bounced: " + who, "Receipt " + receipt.getDocNo() + " was reversed." + advice,
                    "/finance/receipts/bounce/?id=" + receiptId));
        }
        return response(bounce, receipt, customerName, labels);
    }

    private ChequeBounceResponse response(ChequeBounce b, CustomerReceipt receipt, String customerName,
            Map<String, String> labels) {
        return mapper.toResponse(b, receipt, customerName, labels.getOrDefault(b.getReasonCode(), b.getReasonCode()));
    }

    private String customerName(UUID tenantId, UUID customerId) {
        return customers.find(tenantId, customerId).map(CustomerTerms.Terms::name).orElse(null);
    }

    private boolean flagged(int count) {
        return count >= settings.number(FLAG_AFTER);
    }

    private Map<String, String> reasonLabels() {
        return lists.options(REASONS).stream().collect(Collectors.toMap(LookupItem::code, LookupItem::label,
                (a, b) -> a, LinkedHashMap::new));
    }

    private static MarunthagamException invalid(String field, String code, String message) {
        return SettlementForm.invalid(List.of(SettlementForm.fieldError(field, code, message)));
    }
}
