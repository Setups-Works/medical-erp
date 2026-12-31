package com.setupsworks.marunthagam.modules.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.common.persistence.Uuids;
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

/** DLV-01: a branch that is not the business's own is not found. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=hd-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class HomeDeliveryIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void anotherBusinesssBranchIsNotFound() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "hda", "hd-terms");
        mvc.perform(get("/api/v1/sales/delivery").header("Authorization", a.bearer())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/sales/delivery?branchId=" + Uuids.v7()).header("Authorization", a.bearer()))
                .andExpect(status().isNotFound());
    }
}
