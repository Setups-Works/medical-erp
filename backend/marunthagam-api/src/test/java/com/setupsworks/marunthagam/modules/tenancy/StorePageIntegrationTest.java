package com.setupsworks.marunthagam.modules.tenancy;

import java.util.UUID;
import com.setupsworks.marunthagam.security.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** OMN-01: a branch page is public only once published, and only its own business changes it. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=hd-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class StorePageIntegrationTest {

    @Autowired
    MockMvc mvc;

    private static final String PAGE = "/api/v1/branches/{id}/store-page";

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void publishesABranchPage() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sta", "hd-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "stb", "hd-terms");
        // A new business has no branch yet.
        String branch = branch(a);
        String other = branch(b);
        String slug = "shop-" + branch;
        String form = "{\"slug\":\"" + slug + "\",\"published\":%s,\"about\":\"Open late\",\"whatsapp\":\"+919876543210\",\"hours\":[{\"day\":1,\"opens\":\"09:00\",\"closes\":\"%s\"},{\"day\":1,\"opens\":\"17:00\",\"closes\":\"21:00\"}]}";

        call(get(PAGE, branch), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        call(put(PAGE, branch).header("If-Match", "\"0\""), a, form.formatted("false", "18:00")).andExpect(status().isBadRequest());
        call(put(PAGE, branch).header("If-Match", "\"0\""), a, form.formatted("false", "13:00")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(get("/api/v1/public/stores/" + slug)).andExpect(status().isNotFound());
        call(put(PAGE, branch).header("If-Match", "\"0\""), a, form.formatted("true", "13:00")).andExpect(status().isConflict());
        call(put(PAGE, branch).header("If-Match", "\"1\""), a, form.formatted("true", "13:00")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/public/stores/" + slug)).andExpect(status().isOk()).andExpect(jsonPath("$.hours.length()").value(2))
                .andExpect(jsonPath("$.whatsapp").value("+919876543210"));

        // The other business: not this branch, and not this address.
        call(get(PAGE, branch), b, null).andExpect(status().isNotFound());
        call(put(PAGE, branch).header("If-Match", "\"2\""), b, form.formatted("true", "13:00")).andExpect(status().isNotFound());
        call(put(PAGE, other).header("If-Match", "\"0\""), b, form.formatted("true", "13:00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_STORE_ADDRESS_TAKEN"));
    }

    private String branch(SignedUp who) {
        UUID company = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    company, who.tenantId());
            return jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, who.tenantId(), company);
        });
        return branch.toString();
    }

    private ResultActions call(MockHttpServletRequestBuilder request, SignedUp who, String json) throws Exception {
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request.header("Authorization", who.bearer()));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }
}
