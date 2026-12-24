package com.setupsworks.marunthagam.modules.platform.domain;

import java.util.regex.Pattern;

/**
 * Strips what must never sit in a central log (SEC-07, "central logs with redaction"): e-mail addresses, mobile or
 * other long numbers, JWTs, bearer values and long random-looking strings. A second line of defence: callers already
 * avoid putting secrets in the text.
 */
public final class LogRedactor {

    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+\\S+");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\d.])\\+?\\d[\\d\\s-]{8,}\\d(?![\\d.])");
    private static final Pattern SECRET = Pattern.compile("\\b[A-Za-z0-9+/_=-]{24,}\\b");

    private LogRedactor() {
    }

    /** The text with every sensitive part replaced, cut to {@code max} characters; null becomes empty. */
    public static String redact(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = JWT.matcher(text).replaceAll("[token]");
        t = BEARER.matcher(t).replaceAll("[token]");
        t = EMAIL.matcher(t).replaceAll("[email]");
        t = NUMBER.matcher(t).replaceAll("[number]");
        t = SECRET.matcher(t).replaceAll("[secret]");
        t = t.strip();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
