package com.setupsworks.marunthagam.modules.files.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Where clamd listens. Blank host = no scanning (the default); never a secret, so it may sit in the env file. */
@ConfigurationProperties("meno.files.clamav")
public record ClamAvProperties(String host, @DefaultValue("3310") int port, @DefaultValue("10000") int timeoutMs) {

    public boolean enabled() {
        return host != null && !host.isBlank();
    }
}
