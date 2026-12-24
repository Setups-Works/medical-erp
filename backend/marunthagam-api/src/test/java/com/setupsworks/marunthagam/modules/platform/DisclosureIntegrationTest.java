package com.setupsworks.marunthagam.modules.platform;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Responsible disclosure (SEC-16) on PostgreSQL 17: security.txt and the policy are public, the hall of fame shows only
 * published credits, only Marunthagam staff change it (a business token gets nothing), and the rules on a credit hold.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=dis-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Dis@Platform.test",
        "meno.platform.bootstrap.full-name=Disclosure Staff",
        "meno.platform.bootstrap.password=platform-pass-123",
        "meno.platform.disclosure.contact=security@example.test",
        "meno.platform.disclosure.base-url=https://app.example.test"
})
@AutoConfigureMockMvc
class DisclosureIntegrationTest {

    private static final String CREDITS = "/api/v1/platform/security/disclosure-credits";

    @Autowired
    MockMvc mvc;

    private String staff() throws Exception {
        return "Bearer " + JsonPath.read(send(post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"dis@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String credit(String link, String fixedOn, boolean published, String severity) {
        return "{\"reporterName\":\"A. Reporter\",\"reporterLink\":" + (link == null ? "null" : "\"" + link + "\"")
                + ",\"title\":\"Missing rate limit on a public page\",\"severity\":\"" + severity
                + "\",\"reportedOn\":\"2026-11-01\",\"fixedOn\":" + (fixedOn == null ? "null" : "\"" + fixedOn + "\"")
                + ",\"published\":" + published + "}";
    }

    @Test
    void securityTxtAndThePolicyArePublicAndMatchTheFindingsRegister() throws Exception {
        send(get("/.well-known/security.txt"), null, null).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/plain")))
                .andExpect(content().string(containsString("Contact: mailto:security@example.test")))
                .andExpect(content().string(containsString("Canonical: https://app.example.test/.well-known/security.txt")))
                .andExpect(content().string(containsString("Expires: ")));
        send(get("/api/v1/public/security-disclosure"), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.contactEmail").value("security@example.test"))
                .andExpect(jsonPath("$.acknowledgeDays").value(3))
                .andExpect(jsonPath("$.fixTargets[?(@.severity=='CRITICAL')].days").value(7))
                .andExpect(jsonPath("$.safeHarbour").value(false))
                .andExpect(jsonPath("$.hallOfFame").isArray());
    }

    @Test
    void onlyStaffChangeTheHallOfFameAndOnlyPublishedCreditsAreSeen() throws Exception {
        String staff = staff();
        SignedUp business = CrossTenantSupport.signUp(mvc, "disa", "dis-terms");
        // A business token and no token get nothing from the staff endpoints.
        send(get(CREDITS), business.bearer(), null).andExpect(status().is4xxClientError());
        send(post(CREDITS), business.bearer(), credit(null, null, false, "HIGH")).andExpect(status().is4xxClientError());
        send(get(CREDITS), null, null).andExpect(status().isUnauthorized());

        // Rules on a credit.
        send(post(CREDITS), staff, credit(null, null, true, "HIGH")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DISCLOSURE_FIX_REQUIRED"));
        send(post(CREDITS), staff, credit("http://insecure.test", "2026-11-20", false, "HIGH")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DISCLOSURE_LINK_INVALID"));
        send(post(CREDITS), staff, credit(null, "2026-10-01", false, "HIGH")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DISCLOSURE_FIXED_BEFORE_REPORTED"));
        send(post(CREDITS), staff, credit(null, null, false, "NOPE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SECURITY_SEVERITY_UNKNOWN"));
        send(post(CREDITS), staff, credit(null, "2099-01-01", false, "HIGH")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SECURITY_DATE_FUTURE"));

        // Recorded but not published: staff see it, the public does not.
        String created = send(post(CREDITS), staff, credit("https://reporter.example.test", null, false, "HIGH"))
                .andExpect(status().isCreated()).andExpect(header().exists("ETag")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        send(get(CREDITS), staff, null).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(1)));
        send(get("/api/v1/public/security-disclosure"), null, null).andExpect(jsonPath("$.hallOfFame", hasSize(0)));

        // Published once fixed; a stale version is a conflict; no If-Match is refused.
        String publish = credit("https://reporter.example.test", "2026-11-20", true, "HIGH");
        send(put(CREDITS + "/" + id).header("If-Match", "\"9\""), staff, publish).andExpect(status().isConflict());
        send(put(CREDITS + "/" + id), staff, publish).andExpect(status().isPreconditionRequired());
        send(put(CREDITS + "/" + id).header("If-Match", "\"1\""), staff, publish).andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));
        send(get("/api/v1/public/security-disclosure"), null, null).andExpect(jsonPath("$.hallOfFame", hasSize(1)))
                .andExpect(jsonPath("$.hallOfFame[0].reporterName").value("A. Reporter"))
                .andExpect(jsonPath("$.hallOfFame[0].fixedOn").value("2026-11-20"));

        // Unpublished again: gone from the public page, still on the staff list.
        send(put(CREDITS + "/" + id).header("If-Match", "\"2\""), staff, credit("https://reporter.example.test", "2026-11-20", false, "HIGH"))
                .andExpect(status().isOk());
        send(get("/api/v1/public/security-disclosure"), null, null).andExpect(jsonPath("$.hallOfFame", hasSize(0)));
        send(get(CREDITS), staff, null).andExpect(jsonPath("$.items", hasSize(1)));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String authorization, String json) throws Exception {
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
