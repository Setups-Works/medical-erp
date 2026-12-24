package com.setupsworks.marunthagam.modules.inventory.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The nightly stock reconciliation job. {@code enabled} turns the schedule off (tests, one-off environments); the
 * schedule itself is {@code meno.inventory.reconciliation.cron} (default 02:30) in {@code meno.inventory.reconciliation.zone}
 * (default Asia/Kolkata, the pharmacy's day), read by {@code @Scheduled}. A manual run is always allowed.
 */
@ConfigurationProperties("meno.inventory.reconciliation")
public record ReconciliationProperties(@DefaultValue("true") boolean enabled) {
}
