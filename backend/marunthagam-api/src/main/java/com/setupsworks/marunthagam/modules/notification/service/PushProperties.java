package com.setupsworks.marunthagam.modules.notification.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Push to phones. {@code none} (default): off. {@code expo}: Expo's push service, which passes each message to Apple or Google; it needs
 * {@code expo.access-token} ({@code MENO_PUSH_EXPO_ACCESS_TOKEN}), and the Apple and Google keys are kept in the Expo account.
 */
@ConfigurationProperties("meno.push")
public record PushProperties(@DefaultValue("none") String provider, @DefaultValue Expo expo) {

    /** At most {@code maxPerCall} messages go in one call, and {@code attempts} tries are made when the service is busy or down. */
    public record Expo(@DefaultValue("https://exp.host/--/api/v2/push") String url, @DefaultValue("") String accessToken,
            @DefaultValue("10") int timeoutSeconds, @DefaultValue("100") int maxPerCall, @DefaultValue("3") int attempts,
            @DefaultValue("1000") long retryMillis) {
    }
}
