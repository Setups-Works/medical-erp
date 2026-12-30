package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a GST provider needs in the headers of every call: its key, and up to {@link #MAX_HEADERS} more (product, GSTIN, user name...). They are sealed
 * together as one text, the key on the first line and one {@code name:value} line each after it; a key saved before extra headers existed is a text of one line.
 */
public record GspSecret(String key, Map<String, String> headers) {

    public static final int MAX_HEADERS = 6;
    public static final Pattern HEADER_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,59}$");
    public static final Pattern HEADER_VALUE = Pattern.compile("^[\\x20-\\x7E]{1,500}$");
    /** Headers the connection itself sets; a business can't override them. */
    private static final Set<String> RESERVED = Set.of("host", "connection", "content-length", "content-type", "expect", "upgrade", "transfer-encoding");

    public static boolean reserved(String name) {
        return RESERVED.contains(name.toLowerCase(Locale.ROOT));
    }

    public String text() {
        StringBuilder out = new StringBuilder(key);
        headers.forEach((name, value) -> out.append('\n').append(name).append(':').append(value));
        return out.toString();
    }

    public static GspSecret parse(String text) {
        String[] lines = text.split("\n");
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            headers.put(lines[i].substring(0, colon), lines[i].substring(colon + 1));
        }
        return new GspSecret(lines[0], headers);
    }

    /** Never print the values. */
    @Override
    public String toString() {
        return "GspSecret" + headers.keySet();
    }
}
