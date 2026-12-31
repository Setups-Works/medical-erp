package com.setupsworks.marunthagam.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * SEC-10 edge protection through the real filter chain: per-IP ceiling, per-user ceiling (another tenant's user is
 * unaffected: cross-tenant), and the JSON body size cap. Limits are tiny here; production values are configuration.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=edge-terms",
        "meno.rate-limit.enabled=true",
        "meno.rate-limit.rules.signup.capacity=100",
        "meno.rate-limit.ip.capacity=6",
        "meno.rate-limit.user.capacity=3",
        "meno.rate-limit.tenant.capacity=1000",
        "meno.rate-limit.max-request-bytes=2048"
})
@AutoConfigureMockMvc
class EdgeProtectionIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void oneUserCannotExceedTheUserCeilingButAnotherTenantIsUnaffected() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "edge-a", "edge-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "edge-b", "edge-terms");
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/v1/auth/me").header("Authorization", a.bearer()).with(ip("10.20.0.1")))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/auth/me").header("Authorization", a.bearer()).with(ip("10.20.0.1")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("COMMON_RATE_LIMITED"));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", b.bearer()).with(ip("10.20.0.2")))
                .andExpect(status().isOk());
    }

    @Test
    void anonymousFloodFromOneIpIsCutOffWhileOthersPass() throws Exception {
        for (int i = 0; i < 6; i++) {
            mvc.perform(get("/api/v1/auth/signup/options").with(ip("10.30.0.9"))).andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/auth/signup/options").with(ip("10.30.0.9")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("COMMON_RATE_LIMITED"));
        mvc.perform(get("/api/v1/auth/signup/options").with(ip("10.30.0.10"))).andExpect(status().isOk());
    }

    @Test
    void oversizedJsonBodyIsRefusedBeforeItIsRead() throws Exception {
        String big = "{\"identifier\":\"" + "x".repeat(4096) + "\",\"password\":\"p\"}";
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(big)
                        .with(ip("10.40.0.1")))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("COMMON_PAYLOAD_TOO_LARGE"));
    }

    private static RequestPostProcessor ip(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }
}
