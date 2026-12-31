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
 * /platform analytics (DSH-09) and the consent-based support session (PLT-15) on PostgreSQL 17. A support session exists
 * only while the owner's grant is active, can only read, is recorded for the owner on every call, and ends with the
 * grant. Another business's token, and a business token in the staff realm, get nothing. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=ana-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Ana@Platform.test",
        "meno.platform.bootstrap.full-name=Support Person",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class PlatformAnalyticsSupportIntegrationTest {

    private static final String HELP = "/api/v1/onboarding/help";

    @Autowired
    MockMvc mvc;

    private String staff() throws Exception {
        return "Bearer " + JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"ana@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    @Test
    void analyticsCountBusinessesByPlanUsageAndHealth() throws Exception {
        String staff = staff();
        SignedUp a = CrossTenantSupport.signUp(mvc, "anaa", "ana-terms");
        CrossTenantSupport.signUp(mvc, "anab", "ana-terms");

        send(MockMvcRequestBuilders.get("/api/v1/platform/analytics"), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.businesses").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.noPlan").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.usage.devices").exists())
                .andExpect(jsonPath("$.usage.top").isArray())
                .andExpect(jsonPath("$.health.noPlan").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.health.openSecurityAlerts").exists());
        // A business never reaches the staff realm; no token is a 401.
        send(MockMvcRequestBuilders.get("/api/v1/platform/analytics"), a.bearer(), null).andExpect(status().is4xxClientError());
        send(MockMvcRequestBuilders.get("/api/v1/platform/analytics"), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void aSupportSessionNeedsTheOwnersConsentIsReadOnlyAndIsRecorded() throws Exception {
        String staff = staff();
        SignedUp a = CrossTenantSupport.signUp(mvc, "anac", "ana-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "anad", "ana-terms");
        String url = "/api/v1/platform/customers/" + a.tenantId();

        // No consent yet: staff see that, and cannot open a session.
        send(MockMvcRequestBuilders.get(url + "/support-access"), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(false));
        send(MockMvcRequestBuilders.post(url.replace("/customers", "/customers") + "/support-session"), staff, null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUPPORT_ACCESS_NOT_GRANTED"));
        send(MockMvcRequestBuilders.post("/api/v1/platform/customers/00000000-0000-0000-0000-000000000000/support-session"),
                staff, null).andExpect(status().isNotFound());

        // The owner of A allows Marunthagam support for a while.
        send(MockMvcRequestBuilders.post(HELP + "/support-access"), a.bearer(),
                "{\"scope\":\"VIEW\",\"grantedToKind\":\"SUPPORT\",\"hours\":2}").andExpect(status().isCreated());
        send(MockMvcRequestBuilders.get(url + "/support-access"), staff, null).andExpect(jsonPath("$.granted").value(true))
                .andExpect(jsonPath("$.scope").value("VIEW"));
        // B gave nothing: its answer stays "no".
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers/" + b.tenantId() + "/support-access"), staff, null)
                .andExpect(jsonPath("$.granted").value(false));

        String opened = send(MockMvcRequestBuilders.post(url + "/support-session"), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.businessName").exists()).andReturn().getResponse().getContentAsString();
        String support = "Bearer " + JsonPath.read(opened, "$.accessToken");

        // It sees the business (reads), only that business, and cannot change anything.
        send(MockMvcRequestBuilders.get("/api/v1/auth/me"), support, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(a.tenantId().toString()));
        send(MockMvcRequestBuilders.get(HELP), support, null).andExpect(status().isOk());
        send(MockMvcRequestBuilders.post(HELP + "/support-access"), support,
                "{\"scope\":\"VIEW\",\"grantedToKind\":\"SUPPORT\",\"hours\":2}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_READ_ONLY"));
        send(MockMvcRequestBuilders.post("/api/v1/platform/customers/" + a.tenantId() + "/suspend"), support,
                "{\"reason\":\"no\"}").andExpect(status().is4xxClientError());
        // Not the staff realm.
        send(MockMvcRequestBuilders.get("/api/v1/platform/analytics"), support, null).andExpect(status().is4xxClientError());

        // The owner reads what support did: the start and each call.
        send(MockMvcRequestBuilders.get(HELP + "/support-events?page=0&size=50"), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.action=='SUPPORT_SESSION_START')]").isNotEmpty())
                .andExpect(jsonPath("$.items[?(@.action=='SUPPORT_VIEW')]").isNotEmpty());
        // B sees none of it.
        send(MockMvcRequestBuilders.get(HELP + "/support-events?page=0&size=50"), b.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        // The support token only ever works on its own business: B's data is not reachable with it.
        // Ending the consent ends the session at once.
        String grantId = JsonPath.read(send(MockMvcRequestBuilders.get(HELP), a.bearer(), null)
                .andReturn().getResponse().getContentAsString(), "$.activeGrant.id");
        send(MockMvcRequestBuilders.post(HELP + "/support-access/" + grantId + "/revoke").header("If-Match", "\"0\""),
                a.bearer(), null).andExpect(status().isOk());
        send(MockMvcRequestBuilders.get(HELP), support, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_ACCESS_ENDED"));
        send(MockMvcRequestBuilders.post(url + "/support-session"), staff, null).andExpect(status().isConflict());
        // A business token can't open sessions.
        send(MockMvcRequestBuilders.post(url + "/support-session"), b.bearer(), null).andExpect(status().is4xxClientError());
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
