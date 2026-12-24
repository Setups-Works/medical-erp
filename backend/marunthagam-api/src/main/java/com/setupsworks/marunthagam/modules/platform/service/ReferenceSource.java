package com.setupsworks.marunthagam.modules.platform.service;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;

/** Fetches a published reference file (PLT-22). */
public interface ReferenceSource {

    /** The downloaded temporary file (the caller deletes it) and when the source says it changed, or null. */
    record Fetched(Path file, Instant modified) {
    }

    /** @throws IOException when the address is not https, answers anything but 200, or the file is too large */
    Fetched fetch(URI url, long maxBytes) throws IOException;
}
