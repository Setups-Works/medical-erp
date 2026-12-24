package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * The rules for merging a duplicate medicine into another (Item merge, CAT-11). Builder's choice, Prakalya to
 * confirm: two medicines may only be merged when they have the same manufacturer, dosage form and schedule (an unset
 * value only matches an unset one). Pure functions, no database.
 */
public final class ItemMergeRules {

    public static final String FIELD_MANUFACTURER = "manufacturer";
    public static final String FIELD_DOSAGE_FORM = "dosageForm";
    public static final String FIELD_SCHEDULE = "schedule";

    private ItemMergeRules() {
    }

    /** What the two medicines must share. */
    public record Facts(UUID manufacturerId, String dosageForm, String schedule) {
    }

    /** The fields (in a fixed order) on which the two medicines differ; empty when they may be merged. */
    public static List<String> differingFields(Facts keep, Facts merge) {
        List<String> fields = new ArrayList<>();
        if (!Objects.equals(keep.manufacturerId(), merge.manufacturerId())) {
            fields.add(FIELD_MANUFACTURER);
        }
        if (!Objects.equals(normalise(keep.dosageForm()), normalise(merge.dosageForm()))) {
            fields.add(FIELD_DOSAGE_FORM);
        }
        if (!Objects.equals(normalise(keep.schedule()), normalise(merge.schedule()))) {
            fields.add(FIELD_SCHEDULE);
        }
        return fields;
    }

    /** What the person sees for a field name. */
    public static String label(String field) {
        return switch (field) {
            case FIELD_MANUFACTURER -> "manufacturer";
            case FIELD_DOSAGE_FORM -> "dosage form";
            default -> "schedule";
        };
    }

    /** Dosage form ignores case and extra spaces ("Tablet" = "tablet "); blank = not set. */
    private static String normalise(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
