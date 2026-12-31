package com.setupsworks.marunthagam.modules.party.service;

import com.setupsworks.marunthagam.common.persistence.SearchText;

/** The search box of the party lists. */
final class PartySearch {

    private static final int MIN_LETTERS = 2;

    private PartySearch() {
    }

    /** The tidy text, or null when nothing was typed. */
    static String term(String q) {
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        if (term != null && term.length() < MIN_LETTERS) {
            throw PartyErrors.invalid("PARTY_SEARCH_TOO_SHORT", "Type at least " + MIN_LETTERS + " letters to search.");
        }
        return term;
    }
}
