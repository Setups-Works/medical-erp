package com.setupsworks.marunthagam.modules.purchase.domain;

/** Where an indent stands. After it is submitted the status follows what head office did with its lines. */
public enum IndentStatus {
    DRAFT, SUBMITTED, PARTIAL, FULFILLED, CLOSED, CANCELLED;

    /** Waiting for head office, wholly or in part. */
    public boolean isOpen() {
        return this == SUBMITTED || this == PARTIAL;
    }

    /** The status that fits the lines: {@code served} of the {@code handled} ones were ordered or sent, not declined. */
    public static IndentStatus of(long total, long handled, long served) {
        if (handled == 0) {
            return SUBMITTED;
        }
        if (handled < total) {
            return PARTIAL;
        }
        return served > 0 ? FULFILLED : CLOSED;
    }
}
