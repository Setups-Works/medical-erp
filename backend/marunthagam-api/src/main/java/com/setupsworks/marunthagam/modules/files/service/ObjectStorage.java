package com.setupsworks.marunthagam.modules.files.service;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/** Where the bytes of a file live when they are not in the database. Keys are "<tenant id>/<file id>". */
interface ObjectStorage {

    void put(String key, byte[] bytes, String contentType);

    /** The object's bytes; empty when there is no such object. */
    Optional<byte[]> get(String key);

    /** A time-limited GET link that makes the browser save the file under {@code downloadName}. */
    URI presignGet(String key, String downloadName, Duration ttl);
}
