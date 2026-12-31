package com.setupsworks.marunthagam.modules.accounting.service;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/** The refusals several accounting services share. */
final class AccountingErrors {

    private AccountingErrors() {
    }

    static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }

    static MarunthagamException invalid(String code, String message, String field) {
        return invalid(code, message).setProperty("field", field);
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

    static MarunthagamException changedMeanwhile() {
        return conflict("COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    static MarunthagamException supplierNotFound() {
        return notFound("PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
    }

    static MarunthagamException modeLedgerMissing() {
        return refused("ACCOUNTING_LEDGER_MISSING",
                "The books don't know which cash or bank ledger this payment mode uses. Ask the owner to check it.");
    }
}
