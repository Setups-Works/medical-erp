package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Days before expiry at which a party's licence is mentioned (PTY-19; ⚠ figures not yet confirmed). */
@ConfigurationProperties("meno.party.licence-reminder")
public record LicenceReminderProperties(@DefaultValue("true") boolean enabled,
        @DefaultValue({ "30", "15", "7" }) List<Integer> days) {
}
