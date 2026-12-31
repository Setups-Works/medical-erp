package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the medicine reference's composition text, "Aceclofenac (100mg) + Paracetamol (325mg)", into its salts. A strength
 * is only taken when it is a plain number and a unit from the platform list; "10mg/5ml" or "1% w/w" gives the salt
 * without a strength, never a guess.
 */
public final class CompositionText {

    /** {@code strength} and {@code unitCode} are both null when the text doesn't give a strength Marunthagam can store. */
    public record Part(String salt, BigDecimal strength, String unitCode) {
    }

    /** A plus sign that is not inside brackets. */
    private static final Pattern SEPARATOR = Pattern.compile("\\+(?![^(]*\\))");
    /** The last bracket, when it holds a strength ("100mg") or says there is none ("NA"). */
    private static final Pattern STRENGTH = Pattern.compile("^(.+?)\\s*\\(\\s*(\\d[^()]*|NA)\\)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT = Pattern.compile("^(\\d{1,9}(?:\\.\\d{1,3})?)\\s*(\\D+)$");

    private CompositionText() {
    }

    /** {@code unitCodes}: unit label in lower case ("mg") to its code ("MG"). */
    public static List<Part> parse(String text, Map<String, String> unitCodes) {
        List<Part> parts = new ArrayList<>();
        if (text == null) {
            return parts;
        }
        for (String raw : SEPARATOR.split(text)) {
            String piece = raw.trim().replaceAll("\\s+", " ");
            if (piece.isEmpty()) {
                continue;
            }
            Matcher m = STRENGTH.matcher(piece);
            if (!m.matches()) {
                parts.add(new Part(piece, null, null));
                continue;
            }
            Matcher amount = AMOUNT.matcher(m.group(2).trim());
            String unit = amount.matches() ? unitCodes.get(amount.group(2).trim().toLowerCase(Locale.ROOT)) : null;
            BigDecimal strength = unit == null ? null : new BigDecimal(amount.group(1));
            boolean usable = strength != null && strength.signum() > 0;
            parts.add(new Part(m.group(1).trim(), usable ? strength : null, usable ? unit : null));
        }
        return parts;
    }
}
