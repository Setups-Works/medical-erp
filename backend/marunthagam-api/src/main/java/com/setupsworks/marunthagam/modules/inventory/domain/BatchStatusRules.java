package com.setupsworks.marunthagam.modules.inventory.domain;

/**
 * Which status a batch may move to (INV-20). The builder's rules, Prakalya to confirm: an active batch can be blocked
 * or recalled; a blocked one can be recalled or released; a recalled one can only be released (never quietly turned
 * into a mere block).
 */
public final class BatchStatusRules {

    public static final int REASON_MIN = 3;
    public static final int REASON_MAX = 200;

    private BatchStatusRules() {
    }

    public static boolean allowed(BatchStatus from, BatchStatus to) {
        return switch (from) {
            case ACTIVE -> to == BatchStatus.BLOCKED || to == BatchStatus.RECALLED;
            case BLOCKED -> to == BatchStatus.RECALLED || to == BatchStatus.ACTIVE;
            case RECALLED -> to == BatchStatus.ACTIVE;
        };
    }
}
