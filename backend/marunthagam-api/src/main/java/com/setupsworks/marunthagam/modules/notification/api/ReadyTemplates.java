package com.setupsworks.marunthagam.modules.notification.api;

/** Lets a business use Marunthagam's ready-made wording without setting it up first (ADR-0032). */
public interface ReadyTemplates {

    /**
     * True when the business in context has this template approved. A linked phone needs no approval, so there a
     * library message that is not on the business's list yet is copied into it first. Runs in the caller's
     * transaction.
     */
    boolean ready(String name);
}
