package com.setupsworks.marunthagam.modules.auth.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * PLT-33 ({@code meno.auth.sso.*}). {@code apiBase} and {@code webBase} are the public addresses the identity provider and the browser
 * are sent back to. {@code allowInsecureProviders} exists for tests with a local fake provider only.
 */
@ConfigurationProperties("meno.auth.sso")
public record SsoProperties(@DefaultValue("http://localhost:8080") String apiBase, @DefaultValue("http://localhost:3000") String webBase,
        @DefaultValue("10m") Duration attemptTtl, @DefaultValue("false") boolean allowInsecureProviders) {
}
