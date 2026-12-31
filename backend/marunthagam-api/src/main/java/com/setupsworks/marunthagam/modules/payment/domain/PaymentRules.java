package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Pure rules of a supplier payment: money text, tidy text, and the replay fingerprint. No I/O. */
public final class PaymentRules {

    /** Positive money text: up to 14 digits and 4 decimals, as numeric(18,4) holds. Never a JS number, never a float. */
    private static final Pattern MONEY = Pattern.compile("[0-9]{1,14}(\\.[0-9]{1,4})?");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}]");

    private PaymentRules() {
    }

    /** Exact amount at 4 places; empty when the text is not money, or is zero. */
    public static Optional<BigDecimal> positiveMoney(String text) {
        if (text == null || !MONEY.matcher(text).matches()) {
            return Optional.empty();
        }
        BigDecimal v = new BigDecimal(text).setScale(4, java.math.RoundingMode.UNNECESSARY);
        return v.signum() > 0 ? Optional.of(v) : Optional.empty();
    }

    /** Trimmed, inner spaces collapsed; null for blank. */
    public static String tidy(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    public static boolean hasControl(String text) {
        return text != null && CONTROL.matcher(text).find();
    }

    /** A post-dated cheque: dated after the day the payment was made. */
    public static boolean isPdc(java.time.LocalDate chequeDate, java.time.LocalDate paymentDate) {
        return chequeDate != null && chequeDate.isAfter(paymentDate);
    }

    /** SHA-256 of the parts, in order: the same request gives the same text, any change gives another. */
    public static String requestHash(List<String> parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(String.join("\u001f", parts).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
