package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Pure rules of moving stock between the locations (warehouses) of one branch (MKT-06). A location is a warehouse id,
 * or {@code null} for "not assigned to a warehouse". No state, no database.
 */
public final class LocationStockRules {

    /** Source type of the two ledger rows a move writes (and of the move document's number-less identity). */
    public static final String SOURCE_LOCATION_MOVE = "LOCATION_MOVE";
    public static final int NOTE_MIN = 3;
    public static final int NOTE_MAX = 200;
    /** Positive decimal text: up to 14 digits and 4 decimals, as numeric(18,4) holds. */
    private static final Pattern QTY = Pattern.compile("[0-9]{1,14}(\\.[0-9]{1,4})?");

    private LocationStockRules() {
    }

    /** The quantity to move: positive, up to 4 decimals; empty when the text is not such a number or is zero. */
    public static Optional<BigDecimal> parseQty(String text) {
        if (text == null || !QTY.matcher(text).matches()) {
            return Optional.empty();
        }
        BigDecimal qty = new BigDecimal(text).setScale(StockRules.MONEY_SCALE);
        return qty.signum() > 0 ? Optional.of(qty) : Optional.empty();
    }

    /** True when the move goes nowhere: both ends are the same location (two nulls are the same location). */
    public static boolean sameLocation(UUID from, UUID to) {
        return from == null ? to == null : from.equals(to);
    }

    /** The location's stock after taking {@code qty} out, or empty when it does not hold that much. */
    public static Optional<BigDecimal> remainingAfter(BigDecimal onHand, BigDecimal qty) {
        BigDecimal rest = onHand.subtract(qty);
        return rest.signum() < 0 ? Optional.empty() : Optional.of(rest);
    }

    /** Trimmed with runs of spaces collapsed: what is stored and measured against the 3 to 200 limit. */
    public static String tidy(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }

    /** Fingerprint of a move request: the same Idempotency-Key with a different one is refused. */
    public static String requestHash(UUID batchId, UUID from, UUID to, BigDecimal qty, String note) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String canonical = batchId + "|" + from + "|" + to + "|" + qty.toPlainString() + "|" + note;
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
