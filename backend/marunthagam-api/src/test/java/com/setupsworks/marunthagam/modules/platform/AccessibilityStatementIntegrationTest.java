package com.setupsworks.marunthagam.modules.platform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The public accessibility statement (PLT-42): readable without signing in, honest by default, read only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.platform.accessibility.contact-email=access@example.test",
        "meno.platform.accessibility.response-days=5",
        "meno.platform.accessibility.reviewed-on=2026-12-01"
})
@AutoConfigureMockMvc
class AccessibilityStatementIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void anyoneCanReadItWithoutSigningIn() throws Exception {
        mvc.perform(get("/api/v1/public/accessibility")).andExpect(status().isOk())
                .andExpect(jsonPath("$.standard").value("WCAG 2.1")).andExpect(jsonPath("$.level").value("AA"))
                .andExpect(jsonPath("$.conformance").value("PARTIAL"))
                .andExpect(jsonPath("$.independentlyAudited").value(false))
                .andExpect(jsonPath("$.contactEmail").value("access@example.test"))
                .andExpect(jsonPath("$.responseDays").value(5)).andExpect(jsonPath("$.reviewedOn").value("2026-12-01"))
                .andExpect(jsonPath("$.measures.length()").value(5)).andExpect(jsonPath("$.limitations.length()").value(4));
    }

    @Test
    void itIsReadOnlyAndHoldsNoBusinessData() throws Exception {
        mvc.perform(post("/api/v1/public/accessibility")).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/v1/public/accessibility")).andExpect(jsonPath("$.tenantId").doesNotExist());
    }
}
