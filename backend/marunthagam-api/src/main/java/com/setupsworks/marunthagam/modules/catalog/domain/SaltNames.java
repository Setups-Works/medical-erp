package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The salt names inside a composition text: "Paracetamol (IP) 500 mg + Caffeine 65mg" is paracetamol and caffeine. */
public final class SaltNames {

    private SaltNames() {
    }

    public static List<String> of(String composition) {
        if (composition == null) {
            return List.of();
        }
        return Arrays.stream(composition.toLowerCase(Locale.ROOT).split("\\+")).map(SaltNames::name)
                .filter(s -> !s.isEmpty()).distinct().toList();
    }

    /** Drops what is in brackets and everything from the strength on. */
    private static String name(String part) {
        return part.replaceAll("\\([^)]*\\)", " ").replaceAll("(^|\\s)\\d.*$", " ").replaceAll("\\s+", " ").trim();
    }
}
