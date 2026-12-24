package com.setupsworks.marunthagam.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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

/** CRM-10: one business cannot see or read another's segment (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false"
})
@AutoConfigureMockMvc
class SegmentIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void segmentsBelongToOneBusiness() throws Exception {
        SignedUp a = signUp("crmsa");
        SignedUp b = signUp("crmsb");
        UUID id = UUID.randomUUID();
        as(a, post("/api/v1/crm/segments").content("""
                {"id":"%s","name":"Regulars","withinDays":90,"minBills":1,"active":true,"version":-1}""".formatted(id)))
                .andExpect(status().isOk());
        as(a, get("/api/v1/crm/segments/{id}/members", id)).andExpect(status().isOk());
        as(b, get("/api/v1/crm/segments/{id}/members", id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CRM_SEGMENT_NOT_FOUND"));
        as(b, get("/api/v1/crm/segments")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }

    /** Each rule adds its own condition, so every rule alone and all of them together must still be valid SQL. */
    @Test
    void everyRuleFindsMembersAloneAndTogether() throws Exception {
        SignedUp a = signUp("crmsr");
        for (String rules : new String[] { "\"minBills\":1", "\"minSpend\":100", "\"inactiveDays\":30", "\"scheduleCode\":\"H1\"",
                "\"minBills\":1,\"minSpend\":100,\"inactiveDays\":30,\"scheduleCode\":\"H1\"" }) {
            UUID id = UUID.randomUUID();
            as(a, post("/api/v1/crm/segments").content("""
                    {"id":"%s","name":"Rule %s","withinDays":90,%s,"active":true,"version":-1}""".formatted(id, id.toString().substring(0, 8), rules)))
                    .andExpect(status().isOk());
            as(a, get("/api/v1/crm/segments/{id}/members", id)).andExpect(status().isOk());
        }
    }

    private SignedUp signUp(String label) throws Exception {
        return CrossTenantSupport.signUp(mvc, label, "crm-terms");
    }

    private ResultActions as(SignedUp who, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON));
    }
}
