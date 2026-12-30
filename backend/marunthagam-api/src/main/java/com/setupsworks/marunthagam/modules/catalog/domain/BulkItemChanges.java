package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import java.util.Arrays;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;


/**
 * The domain rule for what a bulk update may write: 1 to 3 fields from {@link BulkItemField}, one new value each
 * (the same value for every matched medicine). A blank or null value clears the field. Each value must pass the exact
 * constraints of {@link ItemFieldRules.Fields}, the Edit medicine form's rules.
 */
public final class BulkItemChanges {

    private BulkItemChanges() {
    }

    /**
     * Turns the request's {@code changes} into the allowed fields with trimmed values (null = clear), in the list's
     * order. A field that is not allowed is 422 BULK_FIELD_NOT_ALLOWED; an empty set or a value the Edit form would
     * refuse is 400 COMMON_VALIDATION_FAILED with {@code errors[]} per field (field = {@code changes.<name>}).
     */
    public static Map<BulkItemField, String> parse(Map<String, String> raw, Validator validator) {
        if (raw == null || raw.isEmpty()) {
            throw invalid(List.of(error("changes", "NOT_EMPTY", "Choose at least one field to change.")));
        }
        for (String key : raw.keySet()) {
            if (BulkItemField.byKey(key).isEmpty()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "BULK_FIELD_NOT_ALLOWED",
                        "You can't change \"" + key + "\" in bulk. You can change: " + allowedLabels() + ".");
            }
        }
        Map<BulkItemField, String> changes = new EnumMap<>(BulkItemField.class);
        List<Map<String, String>> errors = new ArrayList<>();
        for (BulkItemField field : BulkItemField.values()) {
            if (!raw.containsKey(field.key())) {
                continue;
            }
            // Checked as typed, before trimming, exactly like the Edit form's request (a tab at the end is refused).
            String typed = raw.get(field.key());
            if (typed != null) {
                for (ConstraintViolation<ItemFieldRules.Fields> v : validator.validateValue(ItemFieldRules.Fields.class,
                        field.key(), typed)) {
                    errors.add(error("changes." + field.key(), code(v), v.getMessage()));
                }
            }
            String value = typed == null || typed.isBlank() ? null : typed.trim();
            changes.put(field, value);
        }
        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        return changes;
    }

    /** {@code {"hsnCode": "3004"}} for the audit entries and the stored job: the field keys with their values. */
    public static Map<String, String> byKey(Map<BulkItemField, String> changes) {
        Map<String, String> out = new LinkedHashMap<>();
        changes.forEach((f, v) -> out.put(f.key(), v));
        return out;
    }

    /** "HSN code, Brand, Dosage form": for messages. */
    public static String allowedLabels() {
        return Arrays.stream(BulkItemField.values()).map(BulkItemField::label).collect(Collectors.joining(", "));
    }

    private static String code(ConstraintViolation<?> v) {
        String simple = v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        return simple.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }

    private static Map<String, String> error(String field, String code, String message) {
        return Map.of("field", field, "code", code, "message", message);
    }

    private static MarunthagamException invalid(List<Map<String, String>> errors) {
        return new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED", "Some request values are not valid.")
                .setProperty("errors", errors);
    }
}
