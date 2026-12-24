package com.setupsworks.marunthagam.modules.files.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Optional S3-compatible object storage for the file store. Off while {@code bucket} is blank (the bytes then stay in the
 * database). {@code endpoint} is blank for AWS itself and set for R2 / B2 / MinIO-compatible stores. Credentials come
 * from the environment, never from git. {@code maxObjectBytes} is the ceiling for a file kept in the bucket (builder's
 * choice, Nitheesh to confirm: 25 MB, well inside a free tier).
 */
@ConfigurationProperties("meno.files.s3")
public record S3Properties(
        String endpoint,
        @DefaultValue("auto") String region,
        String bucket,
        String accessKey,
        String secretKey,
        @DefaultValue("true") boolean pathStyle,
        @DefaultValue("26214400") long maxObjectBytes) {

    public boolean enabled() {
        return bucket != null && !bucket.isBlank();
    }

    public S3Properties {
        if (maxObjectBytes < 1) {
            throw new IllegalArgumentException("meno.files.s3.max-object-bytes must be positive");
        }
    }
}
