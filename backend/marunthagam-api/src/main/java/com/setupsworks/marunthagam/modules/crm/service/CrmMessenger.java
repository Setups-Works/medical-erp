package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.party.api.PartyContact;

/** Sends one customer message: only with their WhatsApp consent, once per occasion, and keeps what happened. */
@Component
class CrmMessenger {

    private final JdbcTemplate jdbc;
    private final PartyContact contacts;
    private final WhatsAppSender whatsapp;
    private final Clock clock;

    CrmMessenger(JdbcTemplate jdbc, PartyContact contacts, WhatsAppSender whatsapp, Clock clock) {
        this.jdbc = jdbc;
        this.contacts = contacts;
        this.whatsapp = whatsapp;
        this.clock = clock;
    }

    boolean enabled() {
        return whatsapp.enabled();
    }

    /** Returns false when this customer already has a message for this occasion. */
    boolean send(UUID tenantId, UUID partyId, String kind, String refKey, UUID campaignId, String template) {
        return send(tenantId, partyId, kind, refKey, campaignId, template, List.of());
    }

    /** {@code extra} fills the template's placeholders after the customer's name. */
    boolean send(UUID tenantId, UUID partyId, String kind, String refKey, UUID campaignId, String template,
            List<String> extra) {
        return send(tenantId, partyId, kind, refKey, campaignId, template, extra, Optional::empty);
    }

    /** {@code document} is asked for only when the message is really going out. */
    boolean send(UUID tenantId, UUID partyId, String kind, String refKey, UUID campaignId, String template,
            List<String> extra, Supplier<Optional<WhatsAppSender.Document>> document) {
        UUID id = UUID.randomUUID();
        // The row goes in first: a second run finds it and does not send again.
        if (jdbc.update("""
                insert into crm_message_log (id, tenant_id, party_id, kind, ref_key, campaign_id, status, reason,
                    created_at)
                values (?, ?, ?, ?, ?, ?, 'NOT_SENT', 'Not sent', ?) on conflict do nothing""",
                id, tenantId, partyId, kind, refKey, campaignId, Timestamp.from(clock.instant())) == 0) {
            return false;
        }
        var contact = contacts.find(tenantId, partyId).orElse(null);
        String status = "NOT_SENT";
        String reason;
        if (contact == null || contact.merged()) {
            reason = "No such customer";
        } else if (!contact.whatsappOptIn()) {
            reason = "No WhatsApp consent";
        } else if (contact.phone() == null || contact.phone().isBlank()) {
            reason = "No mobile number";
        } else if (!whatsapp.enabled()) {
            reason = "WhatsApp is not connected";
        } else {
            try {
                // Only the name goes out: nothing about medicines or health.
                whatsapp.send(new WhatsAppSender.OutgoingWhatsApp(contact.phone(), template, java.util.stream.Stream.concat(java.util.stream.Stream.of(contact.name()), extra.stream()).toList(),
                        kind.toLowerCase(java.util.Locale.ROOT) + " message").with(document.get().orElse(null)));
                status = "SENT";
                reason = null;
            } catch (RuntimeException e) {
                status = "FAILED";
                reason = "The provider could not send it";
            }
        }
        jdbc.update("update crm_message_log set status = ?, reason = ? where tenant_id = ? and id = ?", status, reason,
                tenantId, id);
        return true;
    }
}
