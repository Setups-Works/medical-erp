package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.PermissionHolders;
import com.setupsworks.marunthagam.modules.notification.api.BillDocuments;
import com.setupsworks.marunthagam.modules.notification.api.EmailIdentity;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.party.api.PaymentReminders;
import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PaymentReminderRuleRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends the payment reminders that {@link PaymentReminderService} keeps, for the daily job (PTY-21). A reminder goes to
 * the people who see outstanding and, for a customer, by SMS, email or WhatsApp; a supplier is never messaged. One
 * reminder per bill, due date and day, even if the job runs twice. A notice is not a business record, so sending is not
 * audited; setting the rule is.
 */
@Service
@EnableConfigurationProperties(PaymentReminderProperties.class)
class PaymentReminderDeliveryService implements PaymentReminders {

    static final String RECIPIENTS = "party.outstanding.view";
    private static final Logger log = LoggerFactory.getLogger(PaymentReminderDeliveryService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final PaymentReminderRuleRepository rules;
    private final PartyRepository parties;
    private final ContactPersonRepository contacts;
    private final SettingsFacade settings;
    private final PermissionHolders holders;
    private final InAppNotifier notifier;
    private final SmsSender sms;
    private final TenantSms tenantSms;
    private final EmailSender email;
    private final EmailIdentity identity;
    private final WhatsAppSender whatsapp;
    private final BillDocuments billDocuments;
    private final PaymentReminderProperties properties;
    private final Clock clock;

    PaymentReminderDeliveryService(PaymentReminderRuleRepository rules, PartyRepository parties,
            ContactPersonRepository contacts, SettingsFacade settings, PermissionHolders holders,
            InAppNotifier notifier, SmsSender sms, TenantSms tenantSms, EmailSender email, EmailIdentity identity, WhatsAppSender whatsapp,
            BillDocuments billDocuments, PaymentReminderProperties properties, Clock clock) {
        this.rules = rules;
        this.parties = parties;
        this.contacts = contacts;
        this.settings = settings;
        this.holders = holders;
        this.notifier = notifier;
        this.sms = sms;
        this.tenantSms = tenantSms;
        this.email = email;
        this.identity = identity;
        this.whatsapp = whatsapp;
        this.billDocuments = billDocuments;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> tenantsWithRules() {
        return rules.tenantsWithRules();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Rule> enabledRules() {
        if (!settings.flag(PaymentReminderService.SETTING)) {
            return List.of();
        }
        return rules.findInUse(TenantContext.requireTenantId()).stream().filter(r -> r.getRule().isConfigured())
                .map(r -> new Rule(r.getParty().getId(), r.getParty().getType().name(), r.getParty().getName(),
                        r.getRule().getDaysBefore(), r.getRule().getOverdueEveryDays())).toList();
    }

    @Override
    @Transactional
    public int deliver(UUID partyId, List<DueBill> bills) {
        UUID tenantId = TenantContext.requireTenantId();
        PaymentReminderRule rule = rules.findByTenantIdAndPartyId(tenantId, partyId).orElse(null);
        Party party = parties.findByTenantIdAndId(tenantId, partyId).orElse(null);
        if (rule == null || party == null || !settings.flag(PaymentReminderService.SETTING)) {
            return 0;
        }
        boolean supplier = party.isSupplier();
        String phone = party.getPhone();
        String address = supplier ? null
                : contacts.findPrimary(tenantId, partyId).map(ContactPerson::getEmail).orElse(null);
        List<Integer> days = rule.getDaysBefore();
        int maxSends = settings.number(PaymentReminderService.MAX_SENDS);
        int sent = 0;
        for (DueBill b : bills) {
            boolean late = b.daysBefore() < 0;
            if (late ? !overdueOk(rule, b.daysBefore(), maxSends) : !days.contains(b.daysBefore())) {
                continue;
            }
            if (rules.claim(tenantId, partyId, b.docId(), b.dueDate(), b.daysBefore(), clock.instant()) == 0) {
                continue;
            }
            String when = late ? (-b.daysBefore()) + " days overdue (was due " + DATE.format(b.dueDate()) + ")"
                    : b.daysBefore() == 0 ? "today" : "on " + DATE.format(b.dueDate());
            if (rule.isViaInApp()) {
                var notice = new InAppNotifier.Notice("PAYMENT_DUE",
                        late || b.daysBefore() == 0 ? InAppNotifier.Severity.WARNING : InAppNotifier.Severity.INFO,
                        cut((supplier ? "Pay " : "Collect from ") + party.getName() + (late ? " (overdue)" : " " + when), 120),
                        cut("Bill " + b.docNo() + ", Rs " + b.openAmount() + " is due " + when + ".", 500),
                        "/masters/" + (supplier ? "suppliers" : "customers") + "/detail?id=" + partyId);
                holders.activeUserIds(tenantId, RECIPIENTS).forEach(u -> notifier.notify(u, notice));
            }
            if (!supplier) {
                String text = "Reminder: bill " + b.docNo() + " of Rs " + b.openAmount() + " is due " + when
                        + (late ? ". Please pay now." : ". Please pay on time.");
                if (rule.isViaSms() && phone != null) {
                    // The pharmacy's own registered template first: bill number, amount and due date, in that order.
                    if (tenantSms.ready(SmsSender.PAYMENT_REMINDER)) {
                        List<String> values = List.of(b.docNo(), String.valueOf(b.openAmount()), DATE.format(b.dueDate()));
                        afterCommit(() -> tenantSms.send(SmsSender.PAYMENT_REMINDER, "+91" + phone, values));
                    } else if (sms.ready(SmsSender.PAYMENT_REMINDER)) {
                        afterCommit(() -> sms.send(SmsSender.OutgoingSms.platform(SmsSender.PAYMENT_REMINDER, "+91" + phone, cut(text, 300), cut(text, 300))));
                    }
                }
                if (rule.isViaEmail() && address != null && email.enabled()) {
                    EmailIdentity.Identity from = identity.of(tenantId);
                    afterCommit(() -> email.send(new EmailSender.OutgoingEmail(address, "Payment reminder: bill " + b.docNo(), text,
                            from.senderName(), from.replyTo()).using("PAYMENT_REMINDER", EmailSender.values("billNo", b.docNo(),
                                    "amount", b.openAmount(), "due", when, "dueDate", DATE.format(b.dueDate()),
                                    "request", late ? "Please pay now." : "Please pay on time."))));
                }
                if (rule.isViaWhatsapp() && rule.isWhatsappOptIn() && phone != null && whatsapp.enabled()) {
                    // Made now, while the bill can be read; empty for a due that is not a sales bill.
                    var bill = billDocuments.salesBill(b.docId()).orElse(null);
                    afterCommit(() -> whatsapp.send(new WhatsAppSender.OutgoingWhatsApp("+91" + phone,
                            properties.whatsappTemplate(), List.of(b.docNo(), b.openAmount(), DATE.format(b.dueDate())), text)
                            .with(bill)));
                }
            }
            sent++;
        }
        return sent;
    }

    /** An overdue reminder is the k-th repeat: -7, -14, ... up to the tenant's limit. */
    private static boolean overdueOk(PaymentReminderRule rule, int day, int maxSends) {
        Integer every = rule.getOverdueEveryDays();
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

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).strip();
    }
}
