package com.setupsworks.meno.modules.developer.service;

import java.time.Duration;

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
        @DefaultValue("PT15M") Duration tokenTtl, @DefaultValue("PT24H") Duration renewalOverlap) {
}
