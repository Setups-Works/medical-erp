package com.setupsworks.marunthagam.modules.pricing.service;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;

import org.springframework.dao.DataIntegrityViolationException;

/** What the free-quantity and the trade schemes share: their calendar day, their search and the overlap refusal. */
final class SchemeSearch {

    static final String ALL = "ALL";

    private static final int MIN_SEARCH = 2;

    /** "Today" for a scheme's dates is the pharmacy's calendar day, not UTC's. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /** SQLSTATE the overlap triggers raise. */
    private static final String EXCLUSION_VIOLATION = "23P01";

    private SchemeSearch() {
    }

    static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** A {@link SearchText} pattern; {@code %} when nothing is searched. */
    static String pattern(String q) {
        String search = q == null ? "" : SearchText.tidy(q);
        if (search.isEmpty()) {
            return "%";
        }
        if (search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "PRICING_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return SearchText.contains(search);
    }

    /** Two saves at the same moment: the trigger refuses the second one. */
    static boolean overlaps(DataIntegrityViolationException e) {
        return e.getMostSpecificCause() instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState());
    }
}
