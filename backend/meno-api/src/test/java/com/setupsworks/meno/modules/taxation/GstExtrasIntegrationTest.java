package com.setupsworks.meno.modules.taxation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.TestcontainersConfiguration;

/** GST-12/13/14 and CMP-02: a new business sees no other business's records (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=extras-terms"
})
@AutoConfigureMockMvc
class GstExtrasIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void recordsArePerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "extras", "extras-terms").bearer();
        for (String path : new String[] { "/api/v1/gst/rcm?period=2026-12", "/api/v1/gst/ims?period=2026-12" }) {
            mvc.perform(get(path).header("Authorization", token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(0));
        }
        mvc.perform(get("/api/v1/gst/gstr9?year=2026-27").header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/compliance/schedule-x").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.copies.length()").value(0));
    }
}
