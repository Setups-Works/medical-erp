package com.setupsworks.marunthagam.modules.auth;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** PLT-11 / DSK-05: a person sees and ends only their own sessions; a device's status is answered only to its tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=ses-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class SessionAndDeviceIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void aPersonSeesAndEndsOnlyTheirOwnSessions() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sesa", "ses-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "sesb", "ses-terms");
        String mine = mvc.perform(get("/api/v1/auth/sessions").header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1))).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(mine, "$.items[0].id");
        mvc.perform(delete("/api/v1/auth/sessions/" + id).header("Authorization", b.bearer())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AUTH_SESSION_NOT_FOUND"));
        mvc.perform(get("/api/v1/auth/sessions")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/auth/sessions/" + id).header("Authorization", a.bearer())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/sessions").header("Authorization", a.bearer())).andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void aDeviceStatusFollowsRetirementAndIsTenantScoped() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "deva", "ses-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "devb", "ses-terms");
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, a.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                        state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, a.tenantId(), company);
            return null;
        });
        String created = mvc.perform(post("/api/v1/sync/devices").header("Authorization", a.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"branchId\":\"" + branch + "\",\"name\":\"Counter 1\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        mvc.perform(get("/api/v1/sync/devices/" + id + "/status").header("Authorization", a.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/api/v1/sync/devices/" + id + "/status").header("Authorization", b.bearer())).andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/sync/devices/" + id).header("Authorization", a.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Counter 1\",\"active\":false}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/sync/devices/" + id + "/status").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.active").value(false));
    }
}
