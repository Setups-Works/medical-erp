package com.setupsworks.marunthagam.modules.integrations.ifsc;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Online IFSC directory (ADR-0027). "razorpay" (default) asks ifsc.razorpay.com for codes missing from Marunthagam's own
 * list; "none" uses the list only (tests, offline installs). No key: the service is free and keyless.
 */
@ConfigurationProperties("meno.integrations.ifsc")
public record IfscProviderProperties(
        @DefaultValue("razorpay") String provider,
        @DefaultValue("https://ifsc.razorpay.com") String baseUrl,
        @DefaultValue("5s") Duration timeout) {
}
