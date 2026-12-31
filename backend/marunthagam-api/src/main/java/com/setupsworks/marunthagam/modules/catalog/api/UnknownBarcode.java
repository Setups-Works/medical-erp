package com.setupsworks.marunthagam.modules.catalog.api;

import java.util.List;
import java.util.UUID;

/**
 * What is known about a barcode the counter can't sell (CAT-22): the business's own medicine that is switched off, else
 * the medicine reference. Never fails because a provider is down: billing goes on. The caller checks permission.
 */
public interface UnknownBarcode {

    /** {@code referenceId} pre-fills Add medicine. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "UnknownBarcodeSuggestion")
    record Suggestion(String referenceId, String name, String composition, String manufacturer, String packaging) {
    }

    /** {@code referenceAvailable} false: no provider is set up, or it did not answer. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "UnknownBarcodeFound")
    record Found(UUID inactiveItemId, String inactiveItemName, List<Suggestion> suggestions, boolean referenceAvailable) {
    }

    Found lookUp(UUID tenantId, String code);
}
