package com.setupsworks.marunthagam.modules.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogRedactorTest {

    @Test
    void removesEmailsNumbersTokensAndLongSecrets() {
        assertThat(LogRedactor.redact("owner@example.com failed", 200)).isEqualTo("[email] failed");
        assertThat(LogRedactor.redact("mobile +91 98765 43210 tried", 200)).isEqualTo("mobile [number] tried");
        assertThat(LogRedactor.redact("Authorization: Bearer abc.def.ghi", 200)).isEqualTo("Authorization: [token]");
        assertThat(LogRedactor.redact("jwt eyJhbGciOiJFUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl end", 200)).isEqualTo("jwt [token] end");
        assertThat(LogRedactor.redact("key AbCdEfGhIjKlMnOpQrStUvWxYz0123 leaked", 200)).isEqualTo("key [secret] leaked");
    }

    @Test
    void keepsPlainTextAndCutsToTheLimit() {
        assertThat(LogRedactor.redact("Wrong credentials", 200)).isEqualTo("Wrong credentials");
        assertThat(LogRedactor.redact("12 failed attempts in 10 minutes", 200)).isEqualTo("12 failed attempts in 10 minutes");
        assertThat(LogRedactor.redact("abcdefghij", 5)).isEqualTo("abcde");
        assertThat(LogRedactor.redact(null, 5)).isEmpty();
    }
}
