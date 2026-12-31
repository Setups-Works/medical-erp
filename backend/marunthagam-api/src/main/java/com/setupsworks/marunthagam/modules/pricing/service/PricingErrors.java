package com.setupsworks.marunthagam.modules.pricing.service;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.dao.DataIntegrityViolationException;

/** The refusals several pricing services give. */
final class PricingErrors {

    private PricingErrors() {
    }

    static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
    }

    static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, code, message);
    }

    static MarunthagamException itemNotFound() {
        return notFound("PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }

    static MarunthagamException priceListNotFound() {
        return notFound("PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist.");
    }

    static MarunthagamException versionConflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    /** Whether the database refused a save because of this constraint or index. */
    static boolean brokeRule(DataIntegrityViolationException e, String constraint) {
        return String.valueOf(e.getMostSpecificCause().getMessage()).contains(constraint);
    }
}
