package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/**
 * Field rules of a bundle / kit (CAT-26), pure and unit-tested. The limits are the builder's choices (Prakalya to
 * confirm) and mirror the CHECK constraints of {@code item_bundle} / {@code item_bundle_line}; the number of components
 * is configuration (meno.catalog.bundle.*), not code.
 */
public final class BundleRules {

    public static final int NAME_MAX = 200;
    public static final int CODE_MAX = 30;
    public static final String CODE_PATTERN = "[A-Za-z0-9._/-]{1,30}";
    public static final String CODE_MESSAGE = "Use 1 to 30 letters, digits, dots, hyphens, underscores or slashes.";
    public static final String BARCODE_PATTERN = "[A-Za-z0-9._/-]{3,48}";
    public static final String BARCODE_MESSAGE = "Use 3 to 48 letters, digits, dots, hyphens, underscores or slashes.";
    /** Above 0 and below 100000, up to 4 decimals, as plain decimal text. */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,4})?$";
    public static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 4 decimals.";
    public static final int QTY_SCALE = 4;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);

    private BundleRules() {
    }

    /** Trimmed with runs of spaces collapsed; null when nothing is left. */
    public static String tidy(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    /** Parses a quantity; {@code field} (e.g. {@code components[1].qty}) tells the screen which input to mark. */
    public static BigDecimal qty(String text, String field) {
        if (text == null || !QTY.matcher(text.trim()).matches() || new BigDecimal(text.trim()).signum() <= 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_BUNDLE_QTY_INVALID", QTY_MESSAGE)
                    .setProperty("field", field);
        }
        return new BigDecimal(text.trim()).setScale(QTY_SCALE, RoundingMode.UNNECESSARY);
    }

    /** "2", "0.5", "1.25": no trailing zeros, never exponent notation. */
    public static String qtyText(BigDecimal q) {
        BigDecimal s = q.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }
}
