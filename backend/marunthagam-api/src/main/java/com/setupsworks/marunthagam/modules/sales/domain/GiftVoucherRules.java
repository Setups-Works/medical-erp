package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

/** Pure gift voucher rules (CRM-09): the code, the state and why a voucher can't pay a bill. */
public final class GiftVoucherRules {

    /** No I, O, 0 or 1: a code is read out and typed at the counter. */
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 12;

    private GiftVoucherRules() {
    }

    public enum State { ACTIVE, USED, EXPIRED, CANCELLED, CLOSED }

    public static String newCode(SecureRandom random) {
        StringBuilder out = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            out.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        return out.toString();
    }

    /** What a person typed or scanned, without spaces and hyphens; null when it can't be a code. */
    public static String code(String typed) {
        String c = typed == null ? "" : typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return c.length() == LENGTH && c.chars().allMatch(x -> LETTERS.indexOf(x) >= 0) ? c : null;
    }

    /** ABCD-EFGH-JKLM */
    public static String shown(String code) {
        return code.substring(0, 4) + "-" + code.substring(4, 8) + "-" + code.substring(8);
    }

    /** Enough to tell vouchers apart, not enough to spend one. */
    public static String masked(String code) {
        return "…" + code.substring(8);
    }

    /** The last day counts. */
    public static State state(String status, BigDecimal balance, LocalDate expiresOn, LocalDate day) {
        if (!"ACTIVE".equals(status)) {
            return State.valueOf(status);
        }
        return balance.signum() == 0 ? State.USED : day.isAfter(expiresOn) ? State.EXPIRED : State.ACTIVE;
    }

    /** Why it can't pay a bill of {@code company} that day; null when it can. */
    public static String problem(State state, LocalDate expiresOn, UUID soldBy, UUID company) {
        return switch (state) {
            case USED -> "This voucher has nothing left on it.";
            case EXPIRED -> "This voucher expired on " + expiresOn.getDayOfMonth() + "/" + expiresOn.getMonthValue() + "/" + expiresOn.getYear() + ".";
            case CANCELLED -> "This voucher was refunded.";
            case CLOSED -> "This voucher expired and is closed.";
            case ACTIVE -> soldBy.equals(company) ? null : "This voucher was sold by another company of the business, so it can't be used here.";
        };
    }
}
