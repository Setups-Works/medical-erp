package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * {@code meno.reporting.home.*}: the windows and thresholds of the home dashboard (RPT-01, DSH-08, ANX-05). Builder's
 * choices (no statute applies), recorded in RESEARCHED_ANSWERS.md with confidence C; every one can be changed here.
 * <ul>
 * <li>{@code fastDays}: the look-back of the fast-moving list; {@code slowDays}: a medicine in stock that has not sold in
 * this many days is slow-moving; {@code listSize}: rows in a list widget; {@code scanLimit}: most sold medicines read
 * per branch.</li>
 * <li>{@code insightMinChangePercent}: how big a move (up or down, month to date against the same days last month) earns
 * a sentence; {@code insightMinBase}: the earlier amount must be at least this, so a tiny base never shouts;
 * {@code maxInsights}: cards shown.</li>
 * </ul>
 */
@Validated
@ConfigurationProperties(prefix = "meno.reporting.home")
public record HomeDashboardProperties(
        @DefaultValue("30") @Min(1) @Max(365) int fastDays,
        @DefaultValue("60") @Min(1) @Max(365) int slowDays,
        @DefaultValue("5") @Min(1) @Max(20) int listSize,
        @DefaultValue("5000") @Min(100) @Max(50000) int scanLimit,
        @DefaultValue("30") @Min(1) @Max(1000) int insightMinChangePercent,
        @DefaultValue("1000") @DecimalMin("0") BigDecimal insightMinBase,
        @DefaultValue("4") @Min(1) @Max(10) int maxInsights) {
}
