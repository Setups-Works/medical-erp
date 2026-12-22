package com.setupsworks.meno.modules.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;

/** SEC-06: every rule of the WebAuthn checks, with a software key that makes real ES256 answers. */
class WebAuthnTest {

    private static final String RP = "staff.meno.test";
    private static final String ORIGIN = "https://staff.meno.test";
    private static final Set<String> ORIGINS = Set.of(ORIGIN);
    private static final byte[] CHALLENGE = "0123456789abcdef0123456789abcdef".getBytes();
    private static final String CH = WebAuthn.b64(CHALLENGE);

    private static WebAuthn.NewCredential enrol(SoftwareKey key) {
        SoftwareKey.Created c = key.create(CH);
        return WebAuthn.register(c.clientDataJSON(), c.attestationObject(), CHALLENGE, RP, ORIGINS);
    }

    @Test
    void registersAKeyAndReadsItsCredentialAndPublicKey() throws Exception {
        SoftwareKey key = new SoftwareKey(RP, ORIGIN);
        WebAuthn.NewCredential cred = enrol(key);
        assertThat(cred.credentialId()).isEqualTo(key.credentialId);
        assertThat(cred.publicKey()).isEqualTo(key.publicKey());
        assertThat(cred.signCount()).isZero();
    }

    @Test
    void registrationRefusesAWrongChallengeOriginSiteOrMissingTouch() throws Exception {
        SoftwareKey key = new SoftwareKey(RP, ORIGIN);
        SoftwareKey.Created ok = key.create(CH);
        assertThatThrownBy(() -> WebAuthn.register(ok.clientDataJSON(), ok.attestationObject(), "another-challenge-of-32-bytes!!!".getBytes(), RP, ORIGINS))
                .isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("challenge");
        SoftwareKey.Created otherOrigin = key.create(CH, "https://evil.example", RP, true);
        assertThatThrownBy(() -> WebAuthn.register(otherOrigin.clientDataJSON(), otherOrigin.attestationObject(), CHALLENGE, RP, ORIGINS))
                .isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("different site");
        SoftwareKey.Created otherRp = key.create(CH, ORIGIN, "evil.example", true);
        assertThatThrownBy(() -> WebAuthn.register(otherRp.clientDataJSON(), otherRp.attestationObject(), CHALLENGE, RP, ORIGINS))
                .isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("different site");
        SoftwareKey.Created untouched = key.create(CH, ORIGIN, RP, false);
        assertThatThrownBy(() -> WebAuthn.register(untouched.clientDataJSON(), untouched.attestationObject(), CHALLENGE, RP, ORIGINS))
                .isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("Touch");
        assertThatThrownBy(() -> WebAuthn.register("e30", "AAAA", CHALLENGE, RP, ORIGINS)).isInstanceOf(WebAuthn.Failure.class);
    }

    @Test
    void anAssertionVerifiesAndTheCounterMustMoveForward() throws Exception {
        SoftwareKey key = new SoftwareKey(RP, ORIGIN);
        WebAuthn.NewCredential cred = enrol(key);
        SoftwareKey.Signed first = key.sign(CH);
        long count = WebAuthn.assertion(first.clientDataJSON(), first.authenticatorData(), first.signature(), CHALLENGE, RP, ORIGINS,
                cred.publicKey(), cred.signCount());
        assertThat(count).isEqualTo(1);
        // The same counter again means a copied key.
        SoftwareKey.Signed replay = key.sign(CH, ORIGIN, true, 0);
        assertThatThrownBy(() -> WebAuthn.assertion(replay.clientDataJSON(), replay.authenticatorData(), replay.signature(), CHALLENGE, RP,
                ORIGINS, cred.publicKey(), count)).isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("counter");
    }

    @Test
    void anAssertionWithABadSignatureWrongChallengeOrOtherKeyIsRefused() throws Exception {
        SoftwareKey key = new SoftwareKey(RP, ORIGIN);
        SoftwareKey other = new SoftwareKey(RP, ORIGIN);
        WebAuthn.NewCredential cred = enrol(key);
        SoftwareKey.Signed fromOther = other.sign(CH);
        assertThatThrownBy(() -> WebAuthn.assertion(fromOther.clientDataJSON(), fromOther.authenticatorData(), fromOther.signature(), CHALLENGE,
                RP, ORIGINS, cred.publicKey(), 0)).isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("signature");
        SoftwareKey.Signed ok = key.sign(CH);
        assertThatThrownBy(() -> WebAuthn.assertion(ok.clientDataJSON(), ok.authenticatorData(), ok.signature(),
                "a-different-challenge-of-32-bytes".getBytes(), RP, ORIGINS, cred.publicKey(), 0)).isInstanceOf(WebAuthn.Failure.class)
                .hasMessageContaining("challenge");
        SoftwareKey.Signed wrongOrigin = key.sign(CH, "https://evil.example", true, 1);
        assertThatThrownBy(() -> WebAuthn.assertion(wrongOrigin.clientDataJSON(), wrongOrigin.authenticatorData(), wrongOrigin.signature(),
                CHALLENGE, RP, ORIGINS, cred.publicKey(), 0)).isInstanceOf(WebAuthn.Failure.class);
        SoftwareKey.Signed untouched = key.sign(CH, ORIGIN, false, 1);
        assertThatThrownBy(() -> WebAuthn.assertion(untouched.clientDataJSON(), untouched.authenticatorData(), untouched.signature(),
                CHALLENGE, RP, ORIGINS, cred.publicKey(), 0)).isInstanceOf(WebAuthn.Failure.class).hasMessageContaining("Touch");
    }

    @Test
    void keysThatNeverCountAreAccepted() throws Exception {
        SoftwareKey key = new SoftwareKey(RP, ORIGIN);
        WebAuthn.NewCredential cred = enrol(key);
        SoftwareKey.Signed s = key.sign(CH, ORIGIN, true, 0);
        assertThat(WebAuthn.assertion(s.clientDataJSON(), s.authenticatorData(), s.signature(), CHALLENGE, RP, ORIGINS, cred.publicKey(), 0))
                .isZero();
    }

    @Test
    void malformedCborIsRefusedNotCrashed() {
        assertThatThrownBy(() -> new WebAuthn.Cbor(new byte[] {(byte) 0xBF}).read()).isInstanceOf(WebAuthn.Failure.class);
        assertThatThrownBy(() -> new WebAuthn.Cbor(new byte[] {0x5A, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF}).read())
                .isInstanceOf(WebAuthn.Failure.class);
        assertThatThrownBy(() -> new WebAuthn.Cbor(new byte[0]).read()).isInstanceOf(WebAuthn.Failure.class);
    }
}
