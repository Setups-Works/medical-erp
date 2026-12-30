package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import java.util.Arrays;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;


/**
 * The domain rule for what a bulk update may write: one or more fields from {@link BulkItemField}, one new value each
 * (the same value for every matched medicine). A blank or null value clears the field. Each value must pass the exact
 * constraints of {@link ItemFieldRules.Fields}, the Edit medicine form's rules; the maximum discount is 0 to 100 with
 * up to 2 decimals. That a category exists is checked by the service.
 */
public final class BulkItemChanges {

    /** Two names of 100 and the sign between them. */
    private static final int CATEGORY_MAX = 203;
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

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
            if (field == BulkItemField.MAX_DISCOUNT || field == BulkItemField.CATEGORY) {
                changes.put(field, ownRule(field, typed, errors));
                continue;
            }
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

    /** The fields that are not in {@link ItemFieldRules.Fields}. The discount comes back without trailing zeros. */
    private static String ownRule(BulkItemField field, String typed, List<Map<String, String>> errors) {
        String v = typed == null ? "" : typed.trim();
        if (v.isEmpty()) {
            return null;
        }
        if (field == BulkItemField.CATEGORY) {
            if (v.length() > CATEGORY_MAX || !v.matches(ItemFieldRules.NO_CONTROL)) {
                errors.add(error("changes.category", "INVALID", "Choose one of your categories."));
            }
            return v;
        }
        if (!PERCENT.matcher(v).matches() || new BigDecimal(v).compareTo(HUNDRED) > 0) {
            errors.add(error("changes.maxDiscountPct", "INVALID", "Enter 0 to 100, with up to 2 decimals."));
            return v;
        }
        BigDecimal n = new BigDecimal(v);
        return n.signum() == 0 ? "0" : n.stripTrailingZeros().toPlainString();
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
