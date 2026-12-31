package com.setupsworks.marunthagam.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** ADM-11: one business never sees another's tickets. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sd-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class SupportDeskIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void ticketsArePrivateToTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sda", "sd-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "sdb", "sd-terms");
        String url = "/api/v1/support/tickets";
        mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"subject\":\"Printer\",\"priority\":\"HIGH\",\"body\":\"It does not print.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.messages.length()").value(1));
        mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(url).header("Authorization", b.bearer())).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/platform/support/tickets").header("Authorization", a.bearer()))
                .andExpect(status().is4xxClientError());
    }
}
