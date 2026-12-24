package com.setupsworks.marunthagam.modules.compliance.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Finds an allergy or a repeated salt among the medicines of a bill (CMP-13). Pure; a pharmacist decides what it means. */
public final class SafetyRules {

    /** A brand shorter than this is too common a word to look for in an allergy note. */
    private static final int BRAND_MIN = 4;

    private SafetyRules() {
    }

    /** {@code salts} in lower case. */
    public record Medicine(UUID id, String name, List<String> salts) {
    }

    /**
     * Medicines the allergy note names by salt, by brand or by a drug family that holds one of their salts
     * ("penicillins" matches amoxicillin). A note such as "no allergy to X" also matches: too many warnings is the safe side.
     */
    public static List<Medicine> allergic(String note, List<Medicine> medicines, Map<String, Set<String>> saltsOfFamily) {
        if (note == null || note.isBlank()) {
            return List.of();
        }
        String text = note.toLowerCase(Locale.ROOT);
        List<Set<String>> families = saltsOfFamily.entrySet().stream().filter(f -> mentions(text, f.getKey()))
                .map(Map.Entry::getValue).toList();
        return medicines.stream().filter(m -> m.salts().stream()
                .anyMatch(s -> mentions(text, s) || families.stream().anyMatch(f -> inFamily(f, s))) || brandNamed(text, m.name()))
                .toList();
    }

    /** Each salt found in two or more different medicines. */
    public static Map<String, List<Medicine>> repeated(List<Medicine> medicines) {
        Map<String, List<Medicine>> bySalt = new LinkedHashMap<>();
        for (Medicine m : medicines) {
            for (String salt : m.salts()) {
                bySalt.computeIfAbsent(salt, k -> new ArrayList<>()).add(m);
            }
        }
        bySalt.values().removeIf(list -> list.size() < 2);
        return bySalt;
    }

    /** "diclofenac sodium" is the diclofenac of the family. */
    private static boolean inFamily(Set<String> family, String salt) {
        return family.stream().anyMatch(f -> mentions(salt, f));
    }

    private static boolean brandNamed(String text, String name) {
        String brand = name.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")[0];
        return brand.length() >= BRAND_MIN && mentions(text, brand);
    }

    /** From the start of a word, so a plural still counts. */
    private static boolean mentions(String text, String word) {
        return !word.isBlank() && Pattern.compile("(^|[^a-z0-9])" + Pattern.quote(word)).matcher(text).find();
    }
}
