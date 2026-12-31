package com.setupsworks.marunthagam.common.exit;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What one module does when a business leaves (PLT-37): the data it deletes and the records the law makes it keep. A module that holds either registers a bean of this interface; the Data and residency page and the
 * deletion certificate need no change. Both methods run in the leaving business's tenant context.
 */
public interface ErasureTask {

    /** Upper-case code, for example CUSTOMER_HEALTH. */
    String code();

    /** What it erases, in words (Customer health details). */
    String label();

    /** False for a task that only reports kept records; the certificate then lists no erased line for it. */
    default boolean erases() {
        return true;
    }

    /** Deletes the business's rows of this kind and returns how many went. Return 0 when this task only reports kept records. */
    long erase(UUID tenantId);

    /** Records of this module that the law makes the business keep. Nothing is deleted for them. */
    List<Retained> retained(UUID tenantId);

    /** {@code ruleCode} is a {@code retention_rule.code}; {@code newest} is the date of the newest record, the retention runs from it. */
    record Retained(String ruleCode, String label, long records, LocalDate newest) {
    }
}
