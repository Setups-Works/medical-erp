package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.PermissionHolders;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.api.BillDocuments;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.party.api.PaymentReminders;
import com.setupsworks.marunthagam.modules.party.repository.PartyReminderStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyReminderStore.Party;
import com.setupsworks.marunthagam.modules.party.repository.PartyReminderStore.RuleRow;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * When to remind about a party's bills (PTY-21): up to five "days before the due date" (0 = on the day), and optionally
 * every N days after it while the bill stays unpaid (at most {@code party.reminder_overdue_max_sends} times). A reminder
 * goes to the people who see outstanding (always) and, for a customer, by SMS, email or WhatsApp. A supplier is never
 * messaged: its reminders are for us. WhatsApp goes only when the customer is recorded as having agreed. The whole feature
 * is the tenant setting {@code party.payment_reminders_enabled} (off by default). One reminder per bill, due date and
 * day, even if the job runs twice. A notice is not a business record, so sending is not audited; setting the rule is.
 */
@Service
@EnableConfigurationProperties(PaymentReminderProperties.class)
public class PaymentReminderService implements PaymentReminders {

    public static final String MANAGE = "party.reminder.manage";
    public static final String SETTING = "party.payment_reminders_enabled";
    public static final String MAX_SENDS = "party.reminder_overdue_max_sends";
    static final String RECIPIENTS = "party.outstanding.view";
    private static final Logger log = LoggerFactory.getLogger(PaymentReminderService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final PartyReminderStore store;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final PermissionHolders holders;
    private final InAppNotifier notifier;
    private final SmsSender sms;
    private final TenantSms tenantSms;
    private final EmailSender email;
    private final WhatsAppSender whatsapp;
    private BillDocuments billDocuments;
    private final PaymentReminderProperties properties;
    private final AuditRecorder audit;
    private final Clock clock;

    PaymentReminderService(PartyReminderStore store, SettingsFacade settings, PermissionChecker permissions,
            PermissionHolders holders, InAppNotifier notifier, SmsSender sms, TenantSms tenantSms, EmailSender email, WhatsAppSender whatsapp,
            PaymentReminderProperties properties, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.settings = settings;
        this.permissions = permissions;
        this.holders = holders;
        this.notifier = notifier;
        this.sms = sms;
        this.tenantSms = tenantSms;
        this.email = email;
        this.whatsapp = whatsapp;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the person chose. {@code overdueEveryDays} is null for no overdue reminders. */
    public record RuleInput(List<Integer> daysBefore, boolean viaInApp, boolean viaSms, boolean viaEmail,
            boolean viaWhatsapp, boolean whatsappOptIn, Integer overdueEveryDays) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyReminderView")
    public record ReminderView(UUID partyId, String partyType, boolean featureOn, boolean configured, List<Integer> daysBefore,
            boolean viaInApp, boolean viaSms, boolean viaEmail, boolean viaWhatsapp, boolean whatsappOptIn,
            Integer overdueEveryDays, int overdueMaxSends, boolean smsAvailable, boolean emailAvailable,
            boolean whatsappAvailable, boolean hasEmail, boolean hasPhone, long version) {
    }

    @Transactional(readOnly = true)
    public ReminderView get(UUID partyId) {
        UUID tenantId = TenantContext.requireTenantId();
        Party party = party(tenantId, partyId);
        return view(partyId, party, store.find(tenantId, partyId).orElse(null));
    }

    /** {@code version} is the rule being changed; null only while the party has none. */
    @Transactional
    public ReminderView set(UUID partyId, RuleInput in, Long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Party party = party(tenantId, partyId);
        if (party.merged()) {
            throw PartyMergeService.merged();
        }
        if (!settings.flag(SETTING)) {
            throw unprocessable("PARTY_REMINDERS_OFF", "Payment reminders are switched off. Turn them on in Settings first.");
        }
        List<Integer> clean = in.daysBefore() == null ? List.of()
                : in.daysBefore().stream().filter(d -> d != null).distinct().sorted().toList();
        if (clean.isEmpty() || clean.size() > 5 || clean.stream().anyMatch(d -> d < 0 || d > 60)) {
            throw unprocessable("PARTY_REMINDER_DAYS_INVALID", "Choose 1 to 5 days, each from 0 to 60 days before the due date.");
        }
        if (in.overdueEveryDays() != null && (in.overdueEveryDays() < 1 || in.overdueEveryDays() > 90)) {
            throw unprocessable("PARTY_REMINDER_OVERDUE_INVALID", "Repeat after the due date every 1 to 90 days.");
        }
        if (!in.viaInApp() && !in.viaSms() && !in.viaEmail() && !in.viaWhatsapp()) {
            throw unprocessable("PARTY_REMINDER_CHANNEL_REQUIRED", "Choose at least one way to remind.");
        }
        boolean supplier = "SUPPLIER".equals(party.type());
        if (supplier && (in.viaSms() || in.viaEmail() || in.viaWhatsapp())) {
            throw unprocessable("PARTY_REMINDER_SMS_CUSTOMER_ONLY", "A supplier is never messaged: the reminder is for your team.");
        }
        if ((in.viaSms() || in.viaWhatsapp()) && party.phone() == null) {
            throw unprocessable("PARTY_REMINDER_PHONE_REQUIRED", "Add the customer's phone number before choosing SMS or WhatsApp.");
        }
        if (in.viaEmail() && party.email() == null) {
            throw unprocessable("PARTY_REMINDER_EMAIL_REQUIRED", "Add an email to the customer's main contact before choosing email.");
        }
        if (in.viaWhatsapp() && !in.whatsappOptIn()) {
            throw unprocessable("PARTY_REMINDER_WHATSAPP_CONSENT_REQUIRED", "WhatsApp messages go only to a customer who agreed to receive them. Tick that they agreed.");
        }
        RuleRow before = store.find(tenantId, partyId).orElse(null);
        UUID by = TenantContext.userId().orElse(null);
        // A row that only records consent is not a rule yet, so the screen sends no version for it.
        boolean consentOnly = before != null && before.daysBefore().isEmpty();
        if (consentOnly && version == null) {
            version = before.version();
        }
        if (before == null ? version != null : version == null || before.version() != version) {
            throw CustomerGroupService.conflict();
        }
        RuleRow to = new RuleRow(partyId, clean, in.viaInApp(), in.viaSms(), in.viaEmail(), in.viaWhatsapp(),
                in.whatsappOptIn(), in.overdueEveryDays(), 0);
        if (before == null) {
            store.insert(tenantId, partyId, to, by, clock.instant());
        } else if (!store.update(tenantId, partyId, to, version, by, clock.instant())) {
            throw CustomerGroupService.conflict();
        }
        audit(party, partyId, before == null || consentOnly ? AuditAction.CREATE : AuditAction.UPDATE, "Set the payment reminders");
        return view(partyId, party, store.find(tenantId, partyId).orElseThrow());
    }

    @Transactional
    public void clear(UUID partyId, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Party party = party(tenantId, partyId);
        if (party.merged()) {
            throw PartyMergeService.merged();
        }
        boolean agreed = store.find(tenantId, partyId).map(RuleRow::whatsappOptIn).orElse(false);
        if (!store.delete(tenantId, partyId, version)) {
            throw CustomerGroupService.conflict();
        }
        // Removing the reminders does not withdraw the customer's consent.
        if (agreed) {
            store.insert(tenantId, partyId, consentOnly(partyId), TenantContext.userId().orElse(null), clock.instant());
        }
        audit(party, partyId, AuditAction.DELETE, "Removed the payment reminders");
    }

    /** Records whether a customer agreed to WhatsApp messages. It works with payment reminders switched off. */
    @Transactional
    public ReminderView setWhatsappConsent(UUID partyId, boolean agreed) {
        // Whoever adds or corrects a customer, at the counter too, may record what the customer said.
        if (!permissions.has(MANAGE)) {
            permissions.require(PartyAddService.CUSTOMER_CREATE);
        }
        UUID tenantId = TenantContext.requireTenantId();
        Party party = party(tenantId, partyId);
        if (party.merged()) {
            throw PartyMergeService.merged();
        }
        if ("SUPPLIER".equals(party.type())) {
            throw unprocessable("PARTY_REMINDER_SMS_CUSTOMER_ONLY", "Consent is recorded for customers only.");
        }
        if (agreed && party.phone() == null) {
            throw unprocessable("PARTY_REMINDER_PHONE_REQUIRED", "Add the customer's phone number first.");
        }
        RuleRow before = store.find(tenantId, partyId).orElse(null);
        if (agreed == (before != null && before.whatsappOptIn())) {
            return view(partyId, party, before);
        }
        UUID by = TenantContext.userId().orElse(null);
        if (before == null) {
            store.insert(tenantId, partyId, consentOnly(partyId), by, clock.instant());
        } else if (before.daysBefore().isEmpty() && !agreed) {
            if (!store.delete(tenantId, partyId, before.version())) {
                throw CustomerGroupService.conflict();
            }
        } else {
            boolean whatsappOn = before.viaWhatsapp() && agreed;
            // Withdrawing may remove the only channel; the team is then told instead.
            boolean inApp = before.viaInApp() || !(before.viaSms() || before.viaEmail() || whatsappOn);
            RuleRow to = new RuleRow(partyId, before.daysBefore(), inApp, before.viaSms(), before.viaEmail(), whatsappOn,
                    agreed, before.overdueEveryDays(), 0);
            if (!store.update(tenantId, partyId, to, before.version(), by, clock.instant())) {
                throw CustomerGroupService.conflict();
            }
        }
        audit(party, partyId, AuditAction.UPDATE,
                agreed ? "Recorded that the customer agreed to WhatsApp messages" : "Removed the WhatsApp consent");
        return view(partyId, party, store.find(tenantId, partyId).orElse(null));
    }

    private static RuleRow consentOnly(UUID partyId) {
        return new RuleRow(partyId, List.of(), false, false, false, false, true, null, 0);
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setBillDocuments(BillDocuments billDocuments) {
        this.billDocuments = billDocuments;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> tenantsWithRules() {
        return store.tenantsWithRules();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentReminders.Rule> enabledRules() {
        if (!settings.flag(SETTING)) {
            return List.of();
        }
        return store.enabled(TenantContext.requireTenantId()).stream()
                .map(e -> new PaymentReminders.Rule(e.partyId(), e.type(), e.name(), e.daysBefore(), e.overdueEveryDays())).toList();
    }

    @Override
    @Transactional
    public int deliver(UUID partyId, List<DueBill> bills) {
        UUID tenantId = TenantContext.requireTenantId();
        RuleRow rule = store.find(tenantId, partyId).orElse(null);
        Party party = store.party(tenantId, partyId).orElse(null);
        if (rule == null || party == null || !settings.flag(SETTING)) {
            return 0;
        }
        boolean supplier = "SUPPLIER".equals(party.type());
        int maxSends = settings.number(MAX_SENDS);
        int sent = 0;
        for (DueBill b : bills) {
            boolean late = b.daysBefore() < 0;
            if (late ? !overdueOk(rule, b.daysBefore(), maxSends) : !rule.daysBefore().contains(b.daysBefore())) {
                continue;
            }
            if (!store.claim(tenantId, partyId, b.docId(), b.dueDate(), b.daysBefore(), clock.instant())) {
                continue;
            }
            String when = late ? (-b.daysBefore()) + " days overdue (was due " + DATE.format(b.dueDate()) + ")"
                    : b.daysBefore() == 0 ? "today" : "on " + DATE.format(b.dueDate());
            if (rule.viaInApp()) {
                var notice = new InAppNotifier.Notice("PAYMENT_DUE",
                        late || b.daysBefore() == 0 ? InAppNotifier.Severity.WARNING : InAppNotifier.Severity.INFO,
                        cut((supplier ? "Pay " : "Collect from ") + party.name() + (late ? " (overdue)" : " " + when), 120),
                        cut("Bill " + b.docNo() + ", Rs " + b.openAmount() + " is due " + when + ".", 500),
                        "/masters/" + (supplier ? "suppliers" : "customers") + "/detail?id=" + partyId);
                holders.activeUserIds(tenantId, RECIPIENTS).forEach(u -> notifier.notify(u, notice));
            }
            if (!supplier) {
                String text = "Reminder: bill " + b.docNo() + " of Rs " + b.openAmount() + " is due " + when
                        + (late ? ". Please pay now." : ". Please pay on time.");
                if (rule.viaSms() && party.phone() != null) {
                    // The pharmacy's own registered template first: bill number, amount and due date, in that order.
                    if (tenantSms.ready(SmsSender.PAYMENT_REMINDER)) {
                        List<String> values = List.of(b.docNo(), String.valueOf(b.openAmount()), DATE.format(b.dueDate()));
                        afterCommit(() -> tenantSms.send(SmsSender.PAYMENT_REMINDER, "+91" + party.phone(), values));
                    } else if (sms.ready(SmsSender.PAYMENT_REMINDER)) {
                        afterCommit(() -> sms.send(SmsSender.OutgoingSms.platform(SmsSender.PAYMENT_REMINDER, "+91" + party.phone(), cut(text, 300), cut(text, 300))));
                    }
                }
                if (rule.viaEmail() && party.email() != null && email.enabled()) {
                    afterCommit(() -> email.send(new EmailSender.OutgoingEmail(party.email(), "Payment reminder: bill " + b.docNo(), text)));
                }
                if (rule.viaWhatsapp() && rule.whatsappOptIn() && party.phone() != null && whatsapp.enabled()) {
                    // Made now, while the bill can be read; empty for a due that is not a sales bill.
                    var bill = billDocuments.salesBill(b.docId()).orElse(null);
                    afterCommit(() -> whatsapp.send(new WhatsAppSender.OutgoingWhatsApp("+91" + party.phone(),
                            properties.whatsappTemplate(), List.of(b.docNo(), b.openAmount(), DATE.format(b.dueDate())), text)
                            .with(bill)));
                }
            }
            sent++;
        }
        return sent;
    }

    /** An overdue reminder is the k-th repeat: -7, -14, ... up to the tenant's limit. */
    private static boolean overdueOk(RuleRow rule, int day, int maxSends) {
        Integer every = rule.overdueEveryDays();
        int late = -day;
        return every != null && late % every == 0 && late / every >= 1 && late / every <= maxSends;
    }

    private void afterCommit(Runnable send) {
        Runnable safe = () -> {
            try {
                send.run();
            } catch (RuntimeException e) {
                log.warn("payment reminder message failed", e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safe.run();
                }
            });
        } else {
            safe.run();
        }
    }

    private ReminderView view(UUID partyId, Party party, RuleRow rule) {
        boolean customer = !"SUPPLIER".equals(party.type());
        boolean configured = rule != null && !rule.daysBefore().isEmpty();
        return new ReminderView(partyId, party.type(), settings.flag(SETTING), configured,
                rule == null ? List.of() : rule.daysBefore(), !configured || rule.viaInApp(), rule != null && rule.viaSms(),
                rule != null && rule.viaEmail(), rule != null && rule.viaWhatsapp(), rule != null && rule.whatsappOptIn(),
                rule == null ? null : rule.overdueEveryDays(), settings.number(MAX_SENDS), customer && (sms.ready(SmsSender.PAYMENT_REMINDER) || tenantSms.ready(SmsSender.PAYMENT_REMINDER)),
                customer && email.enabled(), customer && whatsapp.enabled(), party.email() != null, party.phone() != null,
                rule == null ? 0 : rule.version());
    }

    private Party party(UUID tenantId, UUID partyId) {
        Party party = store.party(tenantId, partyId).filter(p -> !"DOCTOR".equals(p.type()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND",
                        "This supplier or customer doesn't exist."));
        permissions.require("SUPPLIER".equals(party.type()) ? SupplierListService.VIEW : CustomerListService.VIEW);
        return party;
    }

    private void audit(Party party, UUID partyId, AuditAction action, String text) {
        audit.record(AuditEvent.of(action, "SUPPLIER".equals(party.type()) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER,
                partyId, text));
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).strip();
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
