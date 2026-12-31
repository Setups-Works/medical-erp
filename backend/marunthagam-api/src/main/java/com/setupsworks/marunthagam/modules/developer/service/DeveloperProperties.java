package com.setupsworks.marunthagam.modules.developer.service;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code meno.developer}: how many keys a business may have, the calls a minute a key starts with and may at most be given,
 * the days until a new key expires unless someone chooses otherwise, how long a token lasts, and how long the old secret
 * still works after a renewal.
 */
@ConfigurationProperties("meno.developer")
public record DeveloperProperties(@DefaultValue("20") int maxKeys, @DefaultValue("60") int defaultRequestsPerMinute,
        @DefaultValue("600") int maxRequestsPerMinute, @DefaultValue("365") int defaultExpiryDays,
        @DefaultValue("PT15M") Duration tokenTtl, @DefaultValue("PT24H") Duration renewalOverlap,
        @DefaultValue Webhook webhook) {

    /**
     * {@code retryAfter}: the waits between tries of one message; when they are used up the message has failed.
     * {@code stopAfter}: failed messages in a row before a webhook is switched off. {@code allowInsecure} is for local
     * development and tests only.
     */
    public record Webhook(@DefaultValue("10") int maxEndpoints,
            @DefaultValue({ "PT1M", "PT5M", "PT30M", "PT2H", "PT6H", "PT12H" }) List<Duration> retryAfter,
            @DefaultValue("10") int stopAfter, @DefaultValue("30") int keepDays, @DefaultValue("50") int batchSize,
            @DefaultValue("PT10S") Duration timeout, @DefaultValue("false") boolean allowInsecure) {
    }
}
