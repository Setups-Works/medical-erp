package com.setupsworks.marunthagam.modules.subscription.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Marunthagam's own Razorpay account, which collects its subscription invoices (not a business's own connection, ADM-01).
 * No key id or secret = online payment is off. No webhook secret = the webhook is refused.
 */
@ConfigurationProperties("meno.platform-billing.gateway")
public record BillingGatewayProperties(@DefaultValue("") String keyId, @DefaultValue("") String keySecret,
        @DefaultValue("") String webhookSecret, @DefaultValue("https://api.razorpay.com/v1") String apiUrl,
        @DefaultValue("100") int reconcileBatch) {

    public boolean enabled() {
        return !keyId.isBlank() && !keySecret.isBlank();
    }

    public boolean testMode() {
        return keyId.startsWith("rzp_test_");
    }

    @Override
    public String toString() {
        return "BillingGatewayProperties[enabled=" + enabled() + "]";
    }
}
