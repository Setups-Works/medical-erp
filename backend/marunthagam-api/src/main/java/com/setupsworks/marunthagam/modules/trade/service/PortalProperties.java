package com.setupsworks.marunthagam.modules.trade.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.trade.portal.*} (WHS-10). {@code linkBase}: the web page a one-time link opens; the token is appended. */
@ConfigurationProperties("meno.trade.portal")
public record PortalProperties(@DefaultValue("http://localhost:3000/portal/?link=") String linkBase,
        @DefaultValue("7d") Duration linkTtl, @DefaultValue("14d") Duration sessionTtl,
        @DefaultValue("10") int passwordMinLength, @DefaultValue("5") int maxFailedAttempts,
        @DefaultValue("15m") Duration lockDuration, @DefaultValue("true") boolean cookieSecure) {
}
