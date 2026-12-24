package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * One tab of the Expiry dashboard (INV-05): either EXPIRED (expiry date before today) or "N days": batches with 0 to N
 * days left, so each window includes the smaller ones (builder's rule, to confirm). The allowed N come from
 * configuration ({@code meno.inventory.expiry-windows-days}); only the word EXPIRED is structural.
 */
public record ExpiryWindow(boolean expired, int days) {

    public static final String EXPIRED_KEY = "EXPIRED";

    public static ExpiryWindow alreadyExpired() {
        return new ExpiryWindow(true, 0);
    }

    public static ExpiryWindow ofDays(int days) {
        return new ExpiryWindow(false, days);
    }

    /**
     * What the client sent, checked against the configured windows: {@code null} or blank means the smallest window;
     * "EXPIRED" or one of {@code allowedDays} is accepted; anything else (including "045" or " 30") is empty.
     */
    public static Optional<ExpiryWindow> parse(String text, List<Integer> allowedDays) {
        if (text == null || text.isBlank()) {
            return Optional.of(ofDays(allowedDays.stream().min(Integer::compare).orElseThrow()));
        }
        if (EXPIRED_KEY.equals(text)) {
            return Optional.of(alreadyExpired());
        }
        if (!text.matches("[1-9][0-9]{0,3}")) {
            return Optional.empty();
        }
        int days = Integer.parseInt(text);
        return allowedDays.contains(days) ? Optional.of(ofDays(days)) : Optional.empty();
    }

    /** "EXPIRED" or "30". */
    public String key() {
        return expired ? EXPIRED_KEY : Integer.toString(days);
    }

    /** The last expiry date inside the window; meaningless for EXPIRED. */
    public LocalDate lastDay(LocalDate today) {
        return today.plusDays(days);
    }
}
