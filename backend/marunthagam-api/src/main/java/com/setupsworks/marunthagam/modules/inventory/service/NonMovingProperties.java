package com.setupsworks.marunthagam.modules.inventory.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Dead / slow-moving stock (INV-13). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): configuration, not code.
 *
 * @param deadDays no sale for this many days (and held at least that long) makes stock dead
 * @param slowWindowDays the sales of this many recent days set the rate
 * @param slowCoverDays stock that would last longer than this many days at that rate is slow moving
 */
@Validated
@ConfigurationProperties("meno.inventory.non-moving")
public record NonMovingProperties(@DefaultValue("180") @Min(1) @Max(1095) int deadDays, @DefaultValue("90") @Min(1) @Max(365) int slowWindowDays,
        @DefaultValue("180") @Min(1) @Max(3650) int slowCoverDays) {
}
