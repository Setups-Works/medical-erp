package com.setupsworks.marunthagam.modules.payment.service;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/** The refusals several payment services share. */
final class PaymentErrors {

    private PaymentErrors() {
    }

    static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }

    static MarunthagamException forbidden(String code, String message) {
        return new MarunthagamException(ErrorKind.FORBIDDEN, code, message);
    }

    static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, code, message);
    }

    static MarunthagamException conflict(String code, String message) {
        return new MarunthagamException(ErrorKind.CONFLICT, code, message);
    }

    static MarunthagamException refused(String code, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message);
    }

    static MarunthagamException stale() {
        return conflict("COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    static MarunthagamException gatewayUnavailable() {
        return new MarunthagamException(ErrorKind.PROVIDER_FAILED, "PAYMENT_GATEWAY_UNAVAILABLE",
                "Razorpay refused the request or could not be reached. Test the keys in Integrations, or try again.");
    }

    static MarunthagamException supplierNotFound() {
        return notFound("PAYMENT_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
    }
}
