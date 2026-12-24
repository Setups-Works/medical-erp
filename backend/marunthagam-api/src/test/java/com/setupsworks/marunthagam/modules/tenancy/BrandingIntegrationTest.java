package com.setupsworks.marunthagam.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/** ADM-20: one business's branding never shows in another. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=br-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class BrandingIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void brandingIsPrivateToTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bra", "br-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "brb", "br-terms");
        String url = "/api/v1/branding";
        mvc.perform(put(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"accent\":\"#112233\"}")).andExpect(status().isOk());
        mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(jsonPath("$.accent").value("#112233"));
        mvc.perform(get(url).header("Authorization", b.bearer())).andExpect(jsonPath("$.accent").doesNotExist());
    }
}
