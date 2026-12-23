package com.setupsworks.meno.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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

    @Test
    void publishesABranchPage() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "sta", "hd-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "stb", "hd-terms");
        String branch = JsonPath.read(body(call(get("/api/v1/branches"), a, null)), "$.items[0].id");
        String other = JsonPath.read(body(call(get("/api/v1/branches"), b, null)), "$.items[0].id");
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
