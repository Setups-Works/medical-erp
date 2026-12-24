package com.setupsworks.marunthagam.modules.sync.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Devices, counters and printer profiles. Builder's choice, Prakalya to confirm: most copies one print may ask for.
 * The database holds the hard ceiling (20); this is the limit users are offered, so it changes without a release.
 */
@Validated
@ConfigurationProperties("meno.sync")
public record SyncProperties(@DefaultValue("5") @Min(1) @Max(20) int printerMaxCopies) {
}
