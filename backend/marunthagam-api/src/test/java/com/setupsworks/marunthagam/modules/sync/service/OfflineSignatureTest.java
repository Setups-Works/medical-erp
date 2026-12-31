package com.setupsworks.marunthagam.modules.sync.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Envelope;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** SEC-02: the same vector as the desktop app (contracts/sync). */
class OfflineSignatureTest {

    @Test
    void verifiesTheSharedVectorAndNothingElse() throws Exception {
        JsonNode v = JsonMapper.builder().build()
                .readTree(Files.readString(Path.of("../../contracts/sync/offline-bill-vector.json")));
        Envelope good = envelope(v, v.get("payload").asString());
        String key = v.get("publicKey").asString();
        assertThat(OfflineSignature.verify(key, good)).isTrue();
        assertThat(OfflineSignature.verify(key, envelope(v, v.get("payload").asString() + " "))).isFalse();
        assertThat(OfflineSignature.verify(null, good)).isFalse();
        assertThat(OfflineSignature.publicKey("not a key")).isNull();
    }

    private static Envelope envelope(JsonNode v, String payload) {
        return new Envelope(UUID.fromString(v.get("deviceId").asString()), UUID.fromString(v.get("key").asString()),
                Instant.parse(v.get("issuedAt").asString()), payload, v.get("signature").asString());
    }
}
