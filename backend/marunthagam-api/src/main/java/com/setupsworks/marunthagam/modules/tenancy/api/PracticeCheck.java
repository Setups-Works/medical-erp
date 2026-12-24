package com.setupsworks.marunthagam.modules.tenancy.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Tells practice mode (AUT-12) that a tour step was really done: the module that owns the document answers. */
public interface PracticeCheck {

    /** The code in {@code practice_tour_step}. */
    String step();

    /** When the first such document was posted in the practice company; empty while there is none. */
    Optional<Instant> doneAt(UUID practiceTenantId);
}
