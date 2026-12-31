package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * When and how to remind about a {@link Party}'s bills (PTY-21), one per party; the party is its key. A rule without days
 * reminds about nothing: it only records that the customer agreed to WhatsApp messages. {@code version} is null until it
 * is saved.
 */
@Entity
@Table(name = "party_reminder_rule")
public class PaymentReminderRule {

    /** {@code overdueEveryDays} is null for no overdue reminders. */
    public record Schedule(List<Integer> daysBefore, boolean viaInApp, boolean viaSms, boolean viaEmail,
            boolean viaWhatsapp, boolean whatsappOptIn, Integer overdueEveryDays) {

        public static Schedule consentOnly() {
            return new Schedule(List.of(), false, false, false, false, true, null);
        }
    }

    @Id
    @Column(name = "party_id")
    private UUID partyId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "days_before", nullable = false)
    private Integer[] daysBefore;

    @Column(name = "via_in_app", nullable = false)
    private boolean viaInApp;

    @Column(name = "via_sms", nullable = false)
    private boolean viaSms;

    @Column(name = "via_email", nullable = false)
    private boolean viaEmail;

    @Column(name = "via_whatsapp", nullable = false)
    private boolean viaWhatsapp;

    @Column(name = "whatsapp_opt_in", nullable = false)
    private boolean whatsappOptIn;

    @Column(name = "overdue_every_days")
    private Integer overdueEveryDays;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(nullable = false)
    private Long version;

    protected PaymentReminderRule() {
    }

    public PaymentReminderRule(Party party, Schedule schedule, UUID by, Instant now) {
        this.partyId = party.getId();
        this.tenantId = party.getTenantId();
        this.createdAt = now;
        this.createdBy = by;
        change(schedule, by, now);
    }

    /** The whole set of values. */
    public void change(Schedule s, UUID by, Instant now) {
        this.daysBefore = s.daysBefore().stream().sorted().toArray(Integer[]::new);
        this.viaInApp = s.viaInApp();
        this.viaSms = s.viaSms();
        this.viaEmail = s.viaEmail();
        this.viaWhatsapp = s.viaWhatsapp();
        this.whatsappOptIn = s.whatsappOptIn();
        this.overdueEveryDays = s.overdueEveryDays();
        this.updatedAt = now;
        this.updatedBy = by;
    }

    /** False while it only records the consent. */
    public boolean isConfigured() {
        return daysBefore.length > 0;
    }

    public UUID getPartyId() {
        return partyId;
    }

    /** Smallest first. */
    public List<Integer> getDaysBefore() {
        return Arrays.stream(daysBefore).sorted().toList();
    }

    public boolean isViaInApp() {
        return viaInApp;
    }

    public boolean isViaSms() {
        return viaSms;
    }

    public boolean isViaEmail() {
        return viaEmail;
    }

    public boolean isViaWhatsapp() {
        return viaWhatsapp;
    }

    public boolean isWhatsappOptIn() {
        return whatsappOptIn;
    }

    public Integer getOverdueEveryDays() {
        return overdueEveryDays;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}
