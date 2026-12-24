package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.Optional;
import java.util.UUID;

/** Practice businesses, for the modules that must treat them differently (printing, signing in to one). */
public interface PracticeCompanies {

    /** True inside a practice company or a practice copy: nothing made there is a real document. */
    boolean isPractice(UUID tenantId);

    /** The company of the current business's practice session; empty when practice isn't on. */
    Optional<UUID> open(UUID tenantId);
}
