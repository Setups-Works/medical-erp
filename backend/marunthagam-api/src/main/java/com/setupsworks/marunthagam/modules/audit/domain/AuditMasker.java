package com.setupsworks.marunthagam.modules.audit.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Masks before / after values before they are stored (audit rule 2). Secrets are hidden whole; contact and identity
 * numbers keep only enough to recognise them (last 4 digits, first letter of an email). Matching is on the key name,
 * case and separators ignored, at any depth.
 */
public final class AuditMasker {

    public static final String HIDDEN = "[hidden]";
    private static final Set<String> SECRET_PARTS = Set.of("password", "secret", "token", "hash", "otp", "apikey",
            "privatekey");
    private static final Set<String> NUMBER_KEYS = Set.of("pan", "aadhaar", "aadhaarno", "accountno",
            "accountnumber");

    private AuditMasker() {
    }

    public static Map<String, Object> mask(Map<String, ?> values) {
        if (values == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        values.forEach((key, value) -> out.put(key, maskValue(key, value)));
        return out;
    }

    private static Object maskValue(String key, Object value) {
        if (value == null) {
            return null;
        }
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (SECRET_PARTS.stream().anyMatch(k::contains)) {
            return HIDDEN;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> nested = new LinkedHashMap<>();
            map.forEach((nk, nv) -> nested.put(String.valueOf(nk), maskValue(String.valueOf(nk), nv)));
            return nested;
        }
        if (value instanceof Collection<?> list) {
            List<Object> items = new ArrayList<>();
            list.forEach(item -> items.add(maskValue(key, item)));
            return items;
        }
        if (!(value instanceof CharSequence text)) {
            return value;
        }
        if (k.endsWith("email")) {
            return maskEmail(text.toString());
        }
        if (k.endsWith("mobile") || k.endsWith("phone") || NUMBER_KEYS.contains(k)) {
            return lastFour(text.toString());
        }
        return value;
    }

    static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return HIDDEN;
        }
        return email.charAt(0) + "•••" + email.substring(at);
    }

    static String lastFour(String number) {
        String compact = number.replaceAll("\\s", "");
        if (compact.length() <= 4) {
            return "••••";
        }
        return "••••" + compact.substring(compact.length() - 4);
    }
}
