package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Set-up help limits (AUT-14), all configuration (rule 13). Defaults live in application.yml
 * ({@code meno.tenancy.help.*}); they are the builder's choices, Prakalya / Nitheesh to confirm.
 * {@code callWindows} are the time-of-day choices for a call request: a stable upper-case code plus the words shown.
 */
@ConfigurationProperties("meno.tenancy.help")
public record HelpProperties(
        @DefaultValue("Asia/Kolkata") String zone,
        List<CallWindow> callWindows,
        @DefaultValue("30") int maxAdvanceDays,
        @DefaultValue("1") int minHours,
        @DefaultValue("24") int defaultHours,
        @DefaultValue("168") int maxHours,
        @DefaultValue("50") int historySize,
        @DefaultValue("20") int eventsPageSize,
        @DefaultValue("100") int eventsMaxPageSize,
        String chatUrl) {

    public record CallWindow(String code, String label) {
    }

    public HelpProperties {
        // The chat desk is the vendor's own link; blank means there is no chat. Only https may be shown to owners.
        chatUrl = chatUrl == null || chatUrl.isBlank() ? null : chatUrl.trim();
        if (chatUrl != null && !chatUrl.startsWith("https://")) {
            throw new IllegalStateException("meno.tenancy.help.chat-url must start with https://");
        }
        if (callWindows == null || callWindows.isEmpty()) {
            throw new IllegalStateException("meno.tenancy.help.call-windows must list at least one window");
        }
        if (minHours < 1 || maxHours < minHours || defaultHours < minHours || defaultHours > maxHours || maxHours > 720) {
            throw new IllegalStateException("meno.tenancy.help hours must satisfy 1 <= min <= default <= max <= 720");
        }
        for (CallWindow w : callWindows) {
            if (w.code() == null || !w.code().matches("[A-Z][A-Z0-9_]{0,29}") || w.label() == null || w.label().isBlank()) {
                throw new IllegalStateException("meno.tenancy.help.call-windows: code A-Z0-9_ and a label are required");
            }
        }
    }
}
