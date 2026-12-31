package com.setupsworks.marunthagam.modules.assistant.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounds-checked reading of a tool call's arguments, and the small JSON schema each tool publishes. */
final class ToolArguments {

    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private ToolArguments() {
    }

    static LocalDate today(Clock clock) {
        return clock.instant().atZone(ZONE).toLocalDate();
    }

    static LocalDate date(Map<String, Object> a, String key, LocalDate fallback) {
        Object v = a.get(key);
        if (v == null) {
            return fallback;
        }
        try {
            return LocalDate.parse(String.valueOf(v));
        } catch (DateTimeParseException e) {
            throw new AssistantTool.BadArgument(key + " must be a date like 2026-01-31");
        }
    }

    static int integer(Map<String, Object> a, String key, int fallback, int min, int max) {
        Object v = a.get(key);
        if (v == null) {
            return fallback;
        }
        int n;
        try {
            n = new java.math.BigDecimal(String.valueOf(v)).intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new AssistantTool.BadArgument(key + " must be a whole number");
        }
        if (n < min || n > max) {
            throw new AssistantTool.BadArgument(key + " must be from " + min + " to " + max);
        }
        return n;
    }

    static String choice(Map<String, Object> a, String key, String fallback, List<String> allowed) {
        Object v = a.get(key);
        String s = v == null ? fallback : String.valueOf(v);
        if (!allowed.contains(s)) {
            throw new AssistantTool.BadArgument(key + " must be one of " + allowed);
        }
        return s;
    }

    static String text(Map<String, Object> a, String key, int min, int max) {
        Object v = a.get(key);
        String s = v == null ? "" : String.valueOf(v).trim();
        if (s.length() < min || s.length() > max) {
            throw new AssistantTool.BadArgument(key + " must be " + min + " to " + max + " characters");
        }
        return s;
    }

    /** The period, at most 366 days and never in the future; defaults to the last 7 days. */
    static LocalDate[] period(Map<String, Object> a, Clock clock) {
        LocalDate today = today(clock);
        LocalDate to = date(a, "to", today);
        LocalDate from = date(a, "from", to.minusDays(6));
        if (from.isAfter(to) || to.isAfter(today) || from.plusDays(366).isBefore(to)) {
            throw new AssistantTool.BadArgument("the period must be at most 366 days, from on or before to, and not in the future");
        }
        return new LocalDate[] { from, to };
    }

    static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("type", "object");
        s.put("properties", properties);
        s.put("required", required);
        s.put("additionalProperties", false);
        return s;
    }

    static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    static Map<String, Object> number(String description) {
        return Map.of("type", "integer", "description", description);
    }
}
