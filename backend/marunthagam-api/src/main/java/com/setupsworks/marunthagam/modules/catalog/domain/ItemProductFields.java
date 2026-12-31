package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.UUID;

/**
 * The identity, control and tax fields a medicine is added with (CAT-02, CAT-14, CAT-25), apart from its
 * {@link ItemGroups}. {@code department} is null for medicines added by import.
 */
public record ItemProductFields(String department, String nature, StorageCondition storageCondition, Unit looseUnit,
        UUID taxRateId, boolean taxInclusive, Integer shelfLifeMonths, Integer warrantyMonths, boolean barcodeEnabled,
        boolean batchEnabled, String remarks) {

    public static final String NATURE_GOODS = "GOODS";

    /** For a medicine added without them (the import). */
    public static final ItemProductFields DEFAULT = new ItemProductFields(null, NATURE_GOODS, null, null, null, false,
            null, null, true, true, null);
}
