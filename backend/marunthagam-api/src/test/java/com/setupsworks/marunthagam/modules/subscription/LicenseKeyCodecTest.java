package com.setupsworks.marunthagam.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;

import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyCodec;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyCodec.Problem;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyHasher;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The license key format (LIC-03). Every case of contracts/licensing/license-key-vectors.json must pass here and in
 * packages/validation (licenseKey.test.ts): the browser and the server read a key the same way.
 */
class LicenseKeyCodecTest {

    private static final Path VECTORS = Path.of("../../contracts/licensing/license-key-vectors.json");

    @Test
    void everySharedVectorPasses() throws IOException {
        JsonNode file = JsonMapper.builder().build().readTree(Files.readString(VECTORS));
        assertThat(file.get("alphabet").asString()).isEqualTo(LicenseKeyCodec.ALPHABET);
        assertThat(file.get("cases").size()).isGreaterThanOrEqualTo(20);
        for (JsonNode c : file.get("cases")) {
            var parsed = LicenseKeyCodec.parse(c.get("input").asString());
            JsonNode expected = c.get("expected");
            String name = c.get("name").asString();
            if (expected.get("ok").asBoolean()) {
                assertThat(parsed.problem()).as(name).isEqualTo(Problem.NONE);
                assertThat(parsed.canonical()).as(name).isEqualTo(expected.get("canonical").asString());
                assertThat(LicenseKeyCodec.format(parsed.canonical())).as(name).isEqualTo(expected.get("display").asString());
            } else {
                assertThat(parsed.problem()).as(name).isEqualTo(Problem.valueOf(expected.get("problem").asString()));
                assertThat(parsed.canonical()).as(name).isNull();
            }
        }
    }

    @Test
    void generatedKeysAreAlwaysValidAndSingleMistakesAreAlwaysCaught() {
        SecureRandom random = new SecureRandom();
        for (int i = 0; i < 300; i++) {
            String key = LicenseKeyCodec.generate(random);
            assertThat(LicenseKeyCodec.parse(LicenseKeyCodec.format(key)).canonical()).isEqualTo(key);
            int at = 4 + random.nextInt(20);
            char other = LicenseKeyCodec.ALPHABET.charAt(
                    (LicenseKeyCodec.ALPHABET.indexOf(key.charAt(at)) + 1 + random.nextInt(31)) % 32);
            String typo = key.substring(0, at) + other + key.substring(at + 1);
            assertThat(LicenseKeyCodec.parse(typo).problem()).isEqualTo(Problem.CHECK);
        }
    }

    @Test
    void onlyTheLastFourAreShownAndNullIsRefused() {
        assertThat(LicenseKeyCodec.last4("MENO5NS3JRB2M24QZRHF7SW3")).isEqualTo("7SW3");
        assertThat(LicenseKeyCodec.parse(null).problem()).isEqualTo(Problem.FORMAT);
    }

    @Test
    void hasherIsKeyedStableAndFailsClosedWithoutAPepper() {
        byte[] pepper = new byte[32];
        java.util.Arrays.fill(pepper, (byte) 7);
        String b64 = Base64.getEncoder().encodeToString(pepper);
        LicenseKeyHasher a = new LicenseKeyHasher(b64);
        LicenseKeyHasher b = new LicenseKeyHasher(Base64.getEncoder().encodeToString(new byte[32]));
        String key = "MENO5NS3JRB2M24QZRHF7SW3";
        assertThat(a.hash(key)).hasSize(32).isEqualTo(a.hash(key)).isNotEqualTo(b.hash(key));
        assertThat(LicenseKeyHasher.fingerprint(a.hash(key))).matches("[0-9a-f]{8}");
        for (String bad : new String[] { "", "   ", "not base64!", Base64.getEncoder().encodeToString(new byte[16]) }) {
            LicenseKeyHasher none = new LicenseKeyHasher(bad);
            assertThat(none.configured()).isFalse();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> none.hash(key))
                    .hasMessageContaining("isn't set up");
        }
    }
}
