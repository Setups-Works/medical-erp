package com.setupsworks.marunthagam.modules.platform.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Windows and thresholds of the platform analytics (DSH-09). Builder's rules, confidence C (RESEARCHED_ANSWERS.md):
 * configuration so they change without a release.
 *
 * @param expiringDays      a paid plan ending within this many days counts as "ending soon"
 * @param trialEndingDays   a trial ending within this many days counts as "trial ending"
 * @param stuckDays         a business older than this that has not finished set-up counts as "stuck in set-up"
 * @param nearLimitPercent  a business using this share or more of a plan limit counts as "near its limit"
 * @param topBusinesses     how many businesses the usage ranking lists
 */
@ConfigurationProperties("meno.platform.analytics")
public record AnalyticsProperties(
        @DefaultValue("30") int expiringDays,
        @DefaultValue("7") int trialEndingDays,
        @DefaultValue("7") int stuckDays,
        @DefaultValue("80") int nearLimitPercent,
        @DefaultValue("5") int topBusinesses) {
}
