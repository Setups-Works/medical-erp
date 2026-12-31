package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The medicine fields a bulk update may change: the ONE allow-list (master bulk update, PLT-25). Only plain attributes
 * that exist on the {@code item} table and that every pharmacy may correct in bulk. Regulatory and identity fields
 * (name, code, schedule, Rx required, manufacturer) are deliberately not here: they are changed one medicine at a
 * time on the Edit medicine page. Rack, reorder level and price list belong
 * to a branch or a list, not to the medicine, and a salesman belongs to a customer: each has its own page.
 *
 * <p>{@code key} is the name in the API and on the Edit medicine form; {@code column} is the SQL column, so the SQL
 * is built only from this fixed list, never from request text. The value rules are {@link ItemFieldRules.Fields}
 * (same property names), so bulk can never write a value the Edit form would refuse. All columns are nullable,
 * so clearing a value is allowed.
 */
public enum BulkItemField {

    HSN_CODE("hsnCode", "hsn_code", "HSN code"),
    BRAND("brand", "brand", "Brand"),
    DOSAGE_FORM("dosageForm", "dosage_form", "Dosage form"),
    /** By name; a sub-category as "Parent > Name", which is unique, unlike the name alone. */
    CATEGORY("category", "category_id", "Category"),
    MAX_DISCOUNT("maxDiscountPct", "max_discount_pct", "Maximum discount %");

    private final String key;
    private final String column;
    private final String label;

    BulkItemField(String key, String column, String label) {
        this.key = key;
        this.column = column;
        this.label = label;
    }

    public String key() {
        return key;
    }

    public String column() {
        return column;
    }

    public String label() {
        return label;
    }

    public static Optional<BulkItemField> byKey(String key) {
        return Arrays.stream(values()).filter(f -> f.key.equals(key)).findFirst();
    }
}
