package com.setupsworks.marunthagam.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;

/** PLT-33: an address a business types must not let the server or a browser be sent somewhere private or unencrypted. */
class SsoProviderUrlTest {

    private final SsoStore store = new SsoStore(null, new SsoProperties("http://api", "http://web", Duration.ofMinutes(10), false));

    @Test
    void onlyPublicHttpsAddressesAreAccepted() {
        assertThat(store.providerUrl("https://8.8.8.8/issuer").getHost()).isEqualTo("8.8.8.8");
        for (String bad : new String[] { "http://8.8.8.8", "https://127.0.0.1", "https://10.0.0.5", "https://192.168.1.1", "https://169.254.169.254", "https://100.64.0.1", "https://[::1]",
                "https://[fc00::1]", "https://user:pass@8.8.8.8", "file:///etc/passwd", "javascript:alert(1)", "", null }) {
            assertThatThrownBy(() -> store.providerUrl(bad)).as(String.valueOf(bad)).isInstanceOf(MarunthagamException.class);
        }
    }
}
