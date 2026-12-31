package com.setupsworks.marunthagam.modules.identity;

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

/** PLT-38: one practice copy each, seen only by the business that made it. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sb-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class SandboxIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void theCopyBelongsToItsMaker() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sba", "sb-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "sbb", "sb-terms");
        String url = "/api/v1/sandbox";
        String body = "{\"email\":\"practice-sba@example.test\",\"mobile\":\"9000012345\","
                + "\"password\":\"Practice-Pass-12345\",\"acceptedTermsVersion\":\"sb-terms\"}";
        mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exists").value(true));
        mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        mvc.perform(get(url).header("Authorization", b.bearer())).andExpect(jsonPath("$.exists").value(false));
    }
}
