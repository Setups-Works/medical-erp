package com.setupsworks.marunthagam.modules.files.api;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Short-lived download links for stored files. A caller checks its own permission first (who may see a prescription
 * scan is the owning module's rule), then asks for a link. Links are for the current tenant only and never last longer
 * than {@link #MAX_TTL}.
 */
public interface FileLinks {

    Duration MAX_TTL = Duration.ofMinutes(5);

    /**
     * A signed GET link for the file, or empty when the file is absent for this tenant or its bytes are not in object
     * storage (then read them with {@link FileStore#get}). Issuing a link is audited.
     *
     * @throws IllegalArgumentException when {@code ttl} is not positive or is longer than {@link #MAX_TTL}
     */
    Optional<URI> downloadLink(UUID id, Duration ttl);
}
