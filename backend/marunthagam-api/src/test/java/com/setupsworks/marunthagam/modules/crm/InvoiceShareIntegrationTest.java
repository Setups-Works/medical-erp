package com.setupsworks.marunthagam.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** NTF-03: another business's message template is invisible, and a bill this business doesn't have can't be shared. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms"
})
@AutoConfigureMockMvc
class InvoiceShareIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void sharingIsPerBusiness() throws Exception {
        var owner = CrossTenantSupport.signUp(mvc, "share-a", "crm-terms");
        var stranger = CrossTenantSupport.signUp(mvc, "share-b", "crm-terms");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into crm_message_setting (tenant_id, invoice_template, updated_at) values (?, 'bill_ready', ?)",
                owner.tenantId(), Timestamp.from(Instant.now())));

        mvc.perform(get("/api/v1/crm/invoice-shares/settings").header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.template").value("bill_ready"));
        mvc.perform(get("/api/v1/crm/invoice-shares/settings").header("Authorization", stranger.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.template").doesNotExist());
        mvc.perform(post("/api/v1/crm/invoice-shares").header("Authorization", stranger.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"invoiceId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/crm/invoice-shares/sms").header("Authorization", stranger.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"invoiceId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
    }
}
