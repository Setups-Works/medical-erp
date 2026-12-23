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

/** GST-03/04/05/10: a new business sees no documents of any other (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=gst-terms"
})
@AutoConfigureMockMvc
class GstReturnIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void returnsArePerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "gst", "gst-terms").bearer();
        for (String path : new String[] { "gstr3b", "itc", "reconciliation" }) {
            mvc.perform(get("/api/v1/gst/returns/" + path).param("period", "2026-12").header("Authorization", token))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/gst/returns/itc").param("period", "2026-12").header("Authorization", token))
                .andExpect(jsonPath("$.items.length()").value(0));
    }
}
