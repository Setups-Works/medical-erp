package com.setupsworks.marunthagam.modules.party.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Payment reminders (PTY-21): the name of the approved WhatsApp template (three placeholders: bill, amount, due date). */
@ConfigurationProperties("meno.party.payment-reminder")
public record PaymentReminderProperties(@DefaultValue("payment_reminder") String whatsappTemplate) {
}
