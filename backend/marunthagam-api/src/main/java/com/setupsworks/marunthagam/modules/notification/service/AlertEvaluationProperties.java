package com.setupsworks.marunthagam.modules.notification.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The alert evaluator (NTF-05). {@code enabled} switches the schedule off (tests, one-off environments); the schedule
 * is {@code meno.notification.alerts.cron} (default: every hour at minute 15, Asia/Kolkata), read by
 * {@code @Scheduled}. {@code maxPerSource} caps the new notices one source may raise for one business in one run, so a
 * first run on a large catalogue does not flood anyone: the rest follow on the next runs.
 */
@ConfigurationProperties("meno.notification.alerts")
public record AlertEvaluationProperties(@DefaultValue("true") boolean enabled,
        @DefaultValue("200") int maxPerSource) {
}
