package com.setupsworks.marunthagam.modules.inventory.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Inventory settings that are business thresholds, so they live in configuration and not in code.
 * {@code nearExpiryDays}: CALCULATIONS.md section 18 says a batch is near expiry when it has this many days or fewer
 * left (90 by default). The documented home is the branch setting {@code inventory.near_expiry_days}; no tenant
 * settings facility exists yet, so until it does this one value applies to every tenant. To be confirmed by the BA.
 */
@Validated
@ConfigurationProperties("meno.inventory")
public record InventoryProperties(@DefaultValue("90") @Min(0) @Max(3650) int nearExpiryDays) {
}
