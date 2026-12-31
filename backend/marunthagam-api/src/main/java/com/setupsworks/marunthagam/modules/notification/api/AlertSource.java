package com.setupsworks.marunthagam.modules.notification.api;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * One kind of alert (NTF-05), implemented by the module that owns the data it watches. The notification module's
 * evaluator calls {@link #scan} for each business whose rule for {@link #code()} is switched on, remembers each
 * finding's {@code key} so the same finding is never delivered twice, and puts the notice in every recipient's
 * centre. A source only reads: it never writes and never notifies by itself. It runs as the business being checked
 * (the tenant comes from {@code TenantContext}); {@code tenantId} is passed so stores can name it in every statement.
 */
public interface AlertSource {

    /**
     * @param key        stable dedupe key, 1 to 200 characters. Include {@link #week(LocalDate)} where the alert should
     *                   repeat weekly while the problem lasts; use only the record's own id and date where it should
     *                   fire once.
     * @param recipients people who get the notice (never empty: a finding nobody can receive is not returned, so it
     *                   is not marked as delivered)
     */
    record Finding(String key, Collection<UUID> recipients, InAppNotifier.Notice notice) {
    }

    /** The alert rule code this source serves, e.g. LOW_STOCK. */
    String code();

    /**
     * @param threshold the business's number for this rule (days or hours), null for a rule without one
     * @param today     the pharmacy's day (Asia/Kolkata)
     */
    List<Finding> scan(UUID tenantId, Integer threshold, LocalDate today, Instant now);

    /** ISO week such as 2026-W51: the period part of a key for alerts that repeat weekly. */
    static String week(LocalDate day) {
        return day.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }

    /** Cuts text to fit a notice field without leaving spaces at the end. */
    static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max).strip();
    }
}
