package com.setupsworks.marunthagam.modules.inventory.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Stock reservation (INV-17). Builder's choice, confidence C: how far ahead a manual reservation may expire. */
@Validated
@ConfigurationProperties("meno.inventory.reservation")
public record StockReservationProperties(@DefaultValue("90") @Min(1) @Max(365) int manualMaxDays) {
}
