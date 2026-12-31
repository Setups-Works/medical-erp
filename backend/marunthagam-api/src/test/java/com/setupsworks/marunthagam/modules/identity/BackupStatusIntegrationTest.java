package com.setupsworks.marunthagam.modules.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** ADM-08: an owner sees the backup status; nobody does without signing in. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=bk-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class BackupStatusIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void needsSignIn() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bka", "bk-terms");
        mvc.perform(get("/api/v1/data-residency/backups").header("Authorization", a.bearer())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/data-residency/backups")).andExpect(status().isUnauthorized());
    }
}
