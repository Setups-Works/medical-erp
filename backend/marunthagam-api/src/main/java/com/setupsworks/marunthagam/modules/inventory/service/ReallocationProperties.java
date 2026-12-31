package com.setupsworks.marunthagam.modules.inventory.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Stock reallocation (INV-22). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): configuration, not code. Short expiry
 * is the near-expiry window of {@link InventoryProperties}.
 *
 * @param nonMovingDays no sale of a medicine at a branch for this many days makes its stock non-moving
 * @param demandWindowDays the sales of this many recent days set a branch's daily demand
 * @param coverDays a branch is suggested enough stock for this many days of its demand
 * @param limit most suggestions one request lists
 */
@Validated
@ConfigurationProperties("meno.inventory.reallocation")
public record ReallocationProperties(@DefaultValue("90") @Min(1) @Max(3650) int nonMovingDays, @DefaultValue("30") @Min(1) @Max(365) int demandWindowDays,
        @DefaultValue("30") @Min(1) @Max(365) int coverDays, @DefaultValue("300") @Min(1) @Max(2000) int limit) {
}
