package com.setupsworks.marunthagam.modules.platform;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * /platform/dashboard and /platform/customers (PLT-15, DSH-09) on PostgreSQL 17: staff see every business with
 * numbers only; a business's token never reaches the staff realm, and staff never reach a business's data. Synthetic
 * data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=cust-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Cust@Platform.test",
        "meno.platform.bootstrap.full-name=Test Admin",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class PlatformCustomersIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void staffSeeEveryBusinessAndBusinessesSeeNothingOfThePlatform() throws Exception {
        String staff = "Bearer " + JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"cust@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
        SignedUp a = CrossTenantSupport.signUp(mvc, "custa", "cust-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "custb", "cust-terms");

        send(MockMvcRequestBuilders.get("/api/v1/platform/dashboard"), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.businesses").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.active").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.joinedLast30Days").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.users").value(greaterThanOrEqualTo(2)));
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers?q=custa"), staff, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(a.tenantId().toString()))
                .andExpect(jsonPath("$.items[0].users").value(1)).andExpect(jsonPath("$.items[0].branches").value(0))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[0].channel").value("STABLE"))
                .andExpect(jsonPath("$.items[0].email").doesNotExist());
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers?q=%25&size=2"), staff, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers?status=SUSPENDED&q=custb"), staff, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers?status=GONE"), staff, null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PLATFORM_CUSTOMER_STATUS_INVALID"));
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers?size=0"), staff, null)
                .andExpect(status().isBadRequest());

        // A business's token never works in the staff realm, whichever business it is.
        for (SignedUp who : new SignedUp[] { a, b }) {
            send(MockMvcRequestBuilders.get("/api/v1/platform/dashboard"), who.bearer(), null)
                    .andExpect(status().is4xxClientError());
            send(MockMvcRequestBuilders.get("/api/v1/platform/customers"), who.bearer(), null)
                    .andExpect(status().is4xxClientError());
        }
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers"), null, null).andExpect(status().isUnauthorized());
        // Staff never reach a business's own endpoints with a platform token.
        send(MockMvcRequestBuilders.get("/api/v1/team"), staff, null).andExpect(status().is4xxClientError());
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String authorization, String json)
            throws Exception {
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
