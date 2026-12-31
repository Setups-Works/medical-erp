package com.setupsworks.marunthagam.modules.files.service;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * {@link ObjectStorage} on any S3-compatible store. Only created when {@code meno.files.s3.bucket} is set. The bucket
 * must be private: nothing here makes an object public, and links are signed GETs that expire.
 */
@Service
@ConditionalOnProperty(prefix = "meno.files.s3", name = "bucket")
class S3ObjectStorage implements ObjectStorage {

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;

    S3ObjectStorage(S3Properties p) {
        if (isBlank(p.accessKey()) || isBlank(p.secretKey())) {
            throw new IllegalStateException("meno.files.s3.bucket is set but access-key / secret-key are not");
        }
        var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create(p.accessKey(), p.secretKey()));
        var s3 = S3Configuration.builder().pathStyleAccessEnabled(p.pathStyle()).build();
        var clientBuilder = S3Client.builder().httpClientBuilder(UrlConnectionHttpClient.builder())
                .credentialsProvider(credentials).region(Region.of(p.region())).serviceConfiguration(s3);
        var presignerBuilder = S3Presigner.builder().credentialsProvider(credentials).region(Region.of(p.region()))
                .serviceConfiguration(s3);
        if (!isBlank(p.endpoint())) {
            clientBuilder.endpointOverride(URI.create(p.endpoint()));
            presignerBuilder.endpointOverride(URI.create(p.endpoint()));
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();
        this.bucket = p.bucket();
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build(),
                RequestBody.fromBytes(bytes));
    }

    @Override
    public Optional<byte[]> get(String key) {
        try {
            return Optional.of(client.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build())
                    .asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    @Override
    public URI presignGet(String key, String downloadName, Duration ttl) {
        // The name is only the suggested save-as name; quotes and control characters are removed so it can't break out.
        String safe = downloadName.replaceAll("[\"\\\\\\p{Cntrl}]", "_");
        var request = GetObjectRequest.builder().bucket(bucket).key(key)
                .responseContentDisposition("attachment; filename=\"" + safe + "\"").build();
        return URI.create(presigner.presignGetObject(
                GetObjectPresignRequest.builder().signatureDuration(ttl).getObjectRequest(request).build())
                .url().toString());
    }

    @PreDestroy
    void close() {
        client.close();
        presigner.close();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
