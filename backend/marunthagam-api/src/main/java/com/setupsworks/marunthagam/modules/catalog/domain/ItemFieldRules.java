package com.setupsworks.marunthagam.modules.catalog.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The one source of the field rules of a medicine (limits follow the {@code item} table, V202611301000): the Edit
 * medicine form's request (and later the Add medicine form) and the medicine import both use these constants, so the
 * same value is accepted or refused with the same message everywhere. Text has no control characters.
 */
public final class ItemFieldRules {

    public static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    public static final String CODE = "\\s*([A-Za-z0-9/_-]{1,30})?\\s*";
    public static final String CODE_MESSAGE = "Use letters, digits, / _ or - only.";
    public static final String PACK_QUANTITY = "\\s*(\\d{1,11}(\\.\\d{1,3})?)?\\s*";
    public static final String PACK_QUANTITY_MESSAGE = "Enter a number like 10 or 2.5.";
    /** 4, 6 or 8 digits. Whether the HSN exists in the tax tables is not checked here (the taxation lookup is not built). */
    public static final String HSN = "\\s*([0-9]{4}([0-9]{2}){0,2})?\\s*";
    public static final String HSN_MESSAGE = "HSN codes have 4, 6 or 8 digits.";
    public static final int CODE_MAX = 30;
    public static final int NAME_MAX = 200;
    public static final int BRAND_MAX = 120;
    public static final int GENERIC_NAME_MAX = 300;
    public static final int COMPOSITION_MAX = 500;
    public static final int DOSAGE_FORM_MAX = 60;
    public static final int PACK_TYPE_MAX = 40;
    public static final int PACK_LABEL_MAX = 120;
    public static final int SCHEDULE_MAX = 10;

    public static final int REMARKS_MAX = 500;
    /** Shelf life and warranty, in whole months: sanity bounds (V202612071530), not business limits. */
    public static final int MONTHS_MAX = 600;
    public static final String MONTHS_MESSAGE = "Enter whole months from 1 to 600.";

    public static final String SCHEDULE_UNKNOWN_MESSAGE = "Choose a schedule from the list.";
    public static final String PACK_QUANTITY_INVALID_MESSAGE = "Pack quantity must be more than zero.";
    public static final String CODE_TAKEN_MESSAGE = "Another medicine already has this code.";

    private ItemFieldRules() {
    }

    /**
     * The text fields a medicine is made of, with the rules above as Bean Validation constraints. The medicine import
     * validates each row against this record; field names are the import's column keys (and the form's field names).
     */
    public record Fields(
            @Size(max = CODE_MAX) @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
            @NotBlank @Size(max = NAME_MAX) @Pattern(regexp = NO_CONTROL) String name,
            @Size(max = NAME_MAX) @Pattern(regexp = NO_CONTROL) String printName,
            @Size(max = BRAND_MAX) @Pattern(regexp = NO_CONTROL) String brand,
            @Size(max = GENERIC_NAME_MAX) @Pattern(regexp = NO_CONTROL) String genericName,
            @Size(max = COMPOSITION_MAX) @Pattern(regexp = NO_CONTROL) String composition,
            @Size(max = NAME_MAX) @Pattern(regexp = NO_CONTROL) String manufacturerName,
            @Size(max = DOSAGE_FORM_MAX) @Pattern(regexp = NO_CONTROL) String dosageForm,
            @Size(max = PACK_TYPE_MAX) @Pattern(regexp = NO_CONTROL) String packType,
            @Pattern(regexp = PACK_QUANTITY, message = PACK_QUANTITY_MESSAGE) String packQuantity,
            @Size(max = PACK_LABEL_MAX) @Pattern(regexp = NO_CONTROL) String packLabel,
            @Size(max = SCHEDULE_MAX) String schedule,
            @Pattern(regexp = HSN, message = HSN_MESSAGE) String hsnCode) {
    }
}
