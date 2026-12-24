package com.setupsworks.marunthagam.modules.notification.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * SMS channel. {@code none} (default): SMS is off. {@code log}: local development only, the message is written to the log so a developer can read the code. {@code http}: POSTs each
 * message as JSON to {@code http.url} with {@code http.api-key} as a bearer token (any gateway that takes that shape, or a thin bridge to one); the account and key are deployment
 * configuration ({@code MENO_SMS_HTTP_URL}, {@code MENO_SMS_HTTP_API_KEY}). {@code dlt}: the TRAI DLT formats a business's registration is checked against (configuration, not code).
 */
@ConfigurationProperties("meno.sms")
public record SmsProperties(@DefaultValue("none") String provider, @DefaultValue Http http, @DefaultValue Dlt dlt) {

    public record Http(@DefaultValue("") String url, @DefaultValue("") String apiKey, @DefaultValue("10") int timeoutSeconds) {
    }

    /** Header 3 to 11 capital letters (6 is the usual), entity and template ids 10 to 25 digits, each variable up to {@code variableMax} characters, a template up to {@code bodyMax}. */
    public record Dlt(@DefaultValue("30") int variableMax, @DefaultValue("600") int bodyMax, @DefaultValue("20") int logSize, @DefaultValue("30") int testGapSeconds) {
    }
}
