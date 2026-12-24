package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Pure rules of a stock adjustment (INV-07), unit tested without a database. All of them are <b>the builder's, not
 * confirmed with the BA</b>:
 * <ul>
 * <li>A line's direction must fit its reason: reason direction DECREASE allows only negative changes, INCREASE only
 * positive ones, ANY both. The direction values are a closed structural set; the reasons themselves are data.</li>
 * <li>Stock may be taken out of any batch (even expired, blocked or recalled: that is how it is written off), but put
 * in only to an ACTIVE batch that has not expired.</li>
 * <li>A balance can never go below zero.</li>
 * </ul>
 */
public final class AdjustmentRules {

    public static final String DIRECTION_ANY = "ANY";
    public static final String DIRECTION_DECREASE = "DECREASE";
    public static final String DIRECTION_INCREASE = "INCREASE";

    /** The status of a batch that stock may be added to. */
    private static final String BATCH_ACTIVE = "ACTIVE";

    /** Up to 14 digits and 4 decimals (numeric(18,4)), an optional minus sign, no exponent, no plus sign. */
    private static final Pattern QTY = Pattern.compile("-?[0-9]{1,14}(\\.[0-9]{1,4})?");

    private AdjustmentRules() {
    }

    /** The quantity text as a 4-decimal number, or empty when it is not a plain decimal of that shape. */
    public static Optional<BigDecimal> parseQty(String text) {
        if (text == null || !QTY.matcher(text).matches()) {
            return Optional.empty();
        }
        return Optional.of(new BigDecimal(text).setScale(StockRules.MONEY_SCALE, RoundingMode.UNNECESSARY));
    }

    /** Does a change of this sign fit the reason's direction? {@code change} is never zero here. */
    public static boolean directionAllows(String direction, BigDecimal change) {
        return switch (direction) {
            case DIRECTION_DECREASE -> change.signum() < 0;
            case DIRECTION_INCREASE -> change.signum() > 0;
            default -> true;
        };
    }

    /** Stock can be put into an ACTIVE batch that has not expired (expiry day itself still counts as in date). */
    public static boolean increaseAllowed(String batchStatus, LocalDate expiryDate, LocalDate today) {
        return BATCH_ACTIVE.equals(batchStatus) && !expiryDate.isBefore(today);
    }

    /** The balance after the change, or empty when it would drop below zero. */
    public static Optional<BigDecimal> balanceAfter(BigDecimal before, BigDecimal change) {
        BigDecimal after = before.add(change).setScale(StockRules.MONEY_SCALE, RoundingMode.UNNECESSARY);
        return after.signum() < 0 ? Optional.empty() : Optional.of(after);
    }

    /** Trimmed with runs of spaces collapsed: what is stored and measured against the 3 to 200 limit. */
    public static String tidy(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }

    /** Fingerprint of a create request: the same Idempotency-Key with a different one is refused. */
    public static String requestHash(String reasonCode, String note, List<String> lineKeys) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String canonical = reasonCode + "|" + note + "|" + String.join(";", lineKeys);
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
