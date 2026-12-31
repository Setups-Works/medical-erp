package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.party.domain.ContactPerson;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule;
import com.setupsworks.marunthagam.modules.party.domain.PaymentReminderRule.Schedule;
import com.setupsworks.marunthagam.modules.party.dto.request.PaymentReminderRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PaymentReminderResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PaymentReminderMapper;
import com.setupsworks.marunthagam.modules.party.mapper.PaymentReminderMapper.Channels;
import com.setupsworks.marunthagam.modules.party.repository.ContactPersonRepository;
import com.setupsworks.marunthagam.modules.party.repository.PaymentReminderRuleRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * When to remind about a party's bills (PTY-21): up to five "days before the due date" (0 = on the day), and optionally
 * every N days after it while the bill stays unpaid (at most {@code party.reminder_overdue_max_sends} times). A supplier
 * is never messaged: its reminders are for us. WhatsApp goes only to a customer recorded as having agreed. The whole
 * feature is the tenant setting {@code party.payment_reminders_enabled} (off by default).
 * {@link PaymentReminderDeliveryService} sends them. Audited.
 */
@Service
public class PaymentReminderService {

    static final String SETTING = "party.payment_reminders_enabled";
    static final String MAX_SENDS = "party.reminder_overdue_max_sends";

    private final PartyAccess access;
    private final PaymentReminderRuleRepository rules;
    private final ContactPersonRepository contacts;
    private final PaymentReminderMapper mapper;
    private final SettingsFacade settings;
    private final SmsSender sms;
    private final TenantSms tenantSms;
    private final EmailSender email;
    private final WhatsAppSender whatsapp;
    private final AuditRecorder audit;
    private final Clock clock;

    PaymentReminderService(PartyAccess access, PaymentReminderRuleRepository rules, ContactPersonRepository contacts,
            PaymentReminderMapper mapper, SettingsFacade settings, SmsSender sms, TenantSms tenantSms,
            EmailSender email, WhatsAppSender whatsapp, AuditRecorder audit, Clock clock) {
        this.access = access;
        this.rules = rules;
        this.contacts = contacts;
        this.mapper = mapper;
        this.settings = settings;
        this.sms = sms;
        this.tenantSms = tenantSms;
        this.email = email;
        this.whatsapp = whatsapp;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PaymentReminderResponse get(UUID partyId) {
        Party party = access.read(partyId);
        return response(party, rules.findByTenantIdAndPartyId(party.getTenantId(), partyId).orElse(null));
    }

    /** {@code version} is the rule being changed; null only while the party has none. */
    @Transactional
    public PaymentReminderResponse set(UUID partyId, PaymentReminderRequest in, Long version) {
        Party party = access.forChange(partyId);
        if (!settings.flag(SETTING)) {
            throw PartyErrors.refused("PARTY_REMINDERS_OFF",
                    "Payment reminders are switched off. Turn them on in Settings first.");
        }
        Schedule schedule = checked(party, in);
        PaymentReminderRule rule = rules.findForUpdate(party.getTenantId(), partyId).orElse(null);
        // A row that only records consent is not a rule yet, so the screen sends no version for it.
        boolean first = rule == null || !rule.isConfigured();
        if (!(version == null ? first : rule != null && rule.getVersion() == version)) {
            throw PartyErrors.conflict();
        }
        rule = save(party, rule, schedule);
        audit(party, first ? AuditAction.CREATE : AuditAction.UPDATE, "Set the payment reminders");
        return response(party, rule);
    }

    @Transactional
    public void clear(UUID partyId, long version) {
        Party party = access.forChange(partyId);
        PaymentReminderRule rule = rules.findForUpdate(party.getTenantId(), partyId)
                .filter(r -> r.getVersion() == version).orElseThrow(PartyErrors::conflict);
        if (rule.isWhatsappOptIn()) {
            save(party, rule, Schedule.consentOnly()); // removing the reminders does not withdraw the consent
        } else {
            rules.delete(rule);
            rules.flush();
        }
        audit(party, AuditAction.DELETE, "Removed the payment reminders");
    }

    /** Records whether a customer agreed to WhatsApp messages. It works with payment reminders switched off. */
    @Transactional
    public PaymentReminderResponse setWhatsappConsent(UUID partyId, boolean agreed) {
        Party party = access.forChange(partyId);
        if (party.isSupplier()) {
            throw PartyErrors.refused("PARTY_REMINDER_SMS_CUSTOMER_ONLY", "Consent is recorded for customers only.");
        }
        if (agreed && party.getPhone() == null) {
            throw PartyErrors.refused("PARTY_REMINDER_PHONE_REQUIRED", "Add the customer's phone number first.");
        }
        PaymentReminderRule rule = rules.findForUpdate(party.getTenantId(), partyId).orElse(null);
        if (agreed == (rule != null && rule.isWhatsappOptIn())) {
            return response(party, rule);
        }
        if (rule == null) {
            rule = save(party, null, Schedule.consentOnly());
        } else if (!rule.isConfigured() && !agreed) {
            rules.delete(rule);
            rules.flush();
            rule = null;
        } else {
            rule = save(party, rule, withConsent(rule, agreed));
        }
        audit(party, AuditAction.UPDATE,
                agreed ? "Recorded that the customer agreed to WhatsApp messages" : "Removed the WhatsApp consent");
        return response(party, rule);
    }

    /** Withdrawing may remove the only channel; the team is then told instead. */
    private static Schedule withConsent(PaymentReminderRule rule, boolean agreed) {
        boolean viaWhatsapp = rule.isViaWhatsapp() && agreed;
        boolean viaInApp = rule.isViaInApp() || !(rule.isViaSms() || rule.isViaEmail() || viaWhatsapp);
        return new Schedule(rule.getDaysBefore(), viaInApp, rule.isViaSms(), rule.isViaEmail(), viaWhatsapp, agreed,
                rule.getOverdueEveryDays());
    }

    private Schedule checked(Party party, PaymentReminderRequest in) {
        List<Integer> days = in.daysBefore() == null ? List.of()
                : in.daysBefore().stream().filter(Objects::nonNull).distinct().sorted().toList();
        if (days.isEmpty() || days.size() > 5 || days.stream().anyMatch(d -> d < 0 || d > 60)) {
            throw PartyErrors.refused("PARTY_REMINDER_DAYS_INVALID",
                    "Choose 1 to 5 days, each from 0 to 60 days before the due date.");
        }
        if (in.overdueEveryDays() != null && (in.overdueEveryDays() < 1 || in.overdueEveryDays() > 90)) {
            throw PartyErrors.refused("PARTY_REMINDER_OVERDUE_INVALID", "Repeat after the due date every 1 to 90 days.");
        }
        if (!in.viaInApp() && !in.viaSms() && !in.viaEmail() && !in.viaWhatsapp()) {
            throw PartyErrors.refused("PARTY_REMINDER_CHANNEL_REQUIRED", "Choose at least one way to remind.");
        }
        if (party.isSupplier() && (in.viaSms() || in.viaEmail() || in.viaWhatsapp())) {
            throw PartyErrors.refused("PARTY_REMINDER_SMS_CUSTOMER_ONLY",
                    "A supplier is never messaged: the reminder is for your team.");
        }
        if ((in.viaSms() || in.viaWhatsapp()) && party.getPhone() == null) {
            throw PartyErrors.refused("PARTY_REMINDER_PHONE_REQUIRED",
                    "Add the customer's phone number before choosing SMS or WhatsApp.");
        }
        if (in.viaEmail() && !hasEmail(party)) {
            throw PartyErrors.refused("PARTY_REMINDER_EMAIL_REQUIRED",
                    "Add an email to the customer's main contact before choosing email.");
        }
        if (in.viaWhatsapp() && !in.whatsappOptIn()) {
            throw PartyErrors.refused("PARTY_REMINDER_WHATSAPP_CONSENT_REQUIRED",
                    "WhatsApp messages go only to a customer who agreed to receive them. Tick that they agreed.");
        }
        return new Schedule(days, in.viaInApp(), in.viaSms(), in.viaEmail(), in.viaWhatsapp(), in.whatsappOptIn(),
                in.overdueEveryDays());
    }

    private PaymentReminderRule save(Party party, PaymentReminderRule rule, Schedule schedule) {
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        if (rule == null) {
            return rules.saveAndFlush(new PaymentReminderRule(party, schedule, by, now));
        }
        rule.change(schedule, by, now);
        return rules.saveAndFlush(rule);
    }

    private PaymentReminderResponse response(Party party, PaymentReminderRule rule) {
        boolean customer = !party.isSupplier();
        return mapper.toResponse(party, rule, settings.flag(SETTING), settings.number(MAX_SENDS), new Channels(
                customer && (sms.ready(SmsSender.PAYMENT_REMINDER) || tenantSms.ready(SmsSender.PAYMENT_REMINDER)),
                customer && email.enabled(), customer && whatsapp.enabled(), hasEmail(party)));
    }

    private boolean hasEmail(Party party) {
        return contacts.findPrimary(party.getTenantId(), party.getId()).map(ContactPerson::getEmail).isPresent();
    }

    private void audit(Party party, AuditAction action, String text) {
        audit.record(AuditEvent.of(action, PartyAccess.auditEntity(party), party.getId(), text));
    }
}
