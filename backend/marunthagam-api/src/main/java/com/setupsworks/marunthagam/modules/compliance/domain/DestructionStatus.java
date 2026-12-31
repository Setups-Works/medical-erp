package com.setupsworks.marunthagam.modules.compliance.domain;

/** A record is never edited: a mistaken one is cancelled and gives its quantities back. */
public enum DestructionStatus {
    POSTED, CANCELLED
}
