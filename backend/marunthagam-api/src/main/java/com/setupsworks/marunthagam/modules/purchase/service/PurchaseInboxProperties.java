package com.setupsworks.marunthagam.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Email intake for supplier bills. Off until both the mail domain and the shared secret are set: a mail provider (or
 * the mail server) for {@code domain} posts each message to the API with the secret.
 *
 * @param domain the domain the private addresses are on
 * @param secret what the provider must send; keep it out of git
 * @param localPrefix what every address starts with, before the business's token
 * @param maxBytes the largest whole email accepted
 * @param maxFiles the most bill files read from one email
 * @param maxPages the most pages read from one PDF
 */
@ConfigurationProperties("meno.purchase.inbox")
public record PurchaseInboxProperties(@DefaultValue("") String domain, @DefaultValue("") String secret,
        @DefaultValue("bills+") String localPrefix, @DefaultValue("15728640") int maxBytes,
        @DefaultValue("10") int maxFiles, @DefaultValue("30") int maxPages,
        @DefaultValue("5242880") long maxFileBytes) {

    public boolean enabled() {
        return !domain.isBlank() && !secret.isBlank();
    }
}
