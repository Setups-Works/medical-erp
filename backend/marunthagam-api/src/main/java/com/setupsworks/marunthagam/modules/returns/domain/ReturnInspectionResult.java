package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * What a pharmacist decides about one returned line (RET-08, DOCUMENT_FIELDS.md section 4). The names are stored in
 * {@code sales_return_line.inspection_result} and protected by a CHECK. The restock mark follows the result: only a
 * SALEABLE line is meant to go back to stock when the return is posted; DAMAGED and EXPIRED are meant for the dump
 * bucket (MKT-04). Both are marks: nothing moves stock here. Labels are the builder's; Prakalya to confirm.
 */
public enum ReturnInspectionResult {
    SALEABLE("Saleable", SalesReturnRules.RestockState.SALEABLE),
    DAMAGED("Damaged", SalesReturnRules.RestockState.NOT_SALEABLE),
    EXPIRED("Expired", SalesReturnRules.RestockState.NOT_SALEABLE);

    private final String label;
    private final SalesReturnRules.RestockState restockState;

    ReturnInspectionResult(String label, SalesReturnRules.RestockState restockState) {
        this.label = label;
        this.restockState = restockState;
    }

    public String label() {
        return label;
    }

    /** The mark the line gets (restock_state) when this result is recorded. */
    public SalesReturnRules.RestockState restockState() {
        return restockState;
    }

    public static Optional<ReturnInspectionResult> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String t = text.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(r -> r.name().equals(t)).findFirst();
    }
}
