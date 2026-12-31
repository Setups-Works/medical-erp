package com.setupsworks.marunthagam.modules.platform;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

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
 * The public status page (ADM-16) on PostgreSQL 17: the page is public and shows only published notices, only Marunthagam staff
 * write (a business token gets nothing), maintenance needs its notice period, and an incident is closed by an update.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sta-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Sta@Platform.test",
        "meno.platform.bootstrap.full-name=Status Staff",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class StatusPageIntegrationTest {

    private static final String NOTICES = "/api/v1/platform/status/notices";
    private static final String PUBLIC = "/api/v1/public/status";

    @Autowired
    MockMvc mvc;

    private String staff() throws Exception {
        return "Bearer " + JsonPath.read(send(post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"sta@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String incident(String impact, boolean published) {
        return "{\"kind\":\"INCIDENT\",\"title\":\"Slow billing screen\",\"impact\":\"" + impact + "\",\"startsAt\":\""
                + Instant.now().minus(10, ChronoUnit.MINUTES) + "\",\"published\":" + published + ",\"message\":\"We are looking into it.\"}";
    }

    private static String maintenance(long startsInHours, boolean published) {
        Instant start = Instant.now().plus(startsInHours, ChronoUnit.HOURS);
        return "{\"kind\":\"MAINTENANCE\",\"title\":\"Database upgrade\",\"impact\":\"MINOR\",\"startsAt\":\"" + start
                + "\",\"endsAt\":\"" + start.plus(2, ChronoUnit.HOURS) + "\",\"published\":" + published
                + ",\"message\":\"Billing is read only for about two hours.\"}";
    }

    @Test
    void onlyStaffWriteAndThePublicSeesPublishedNoticesOnly() throws Exception {
        String staff = staff();
        SignedUp business = CrossTenantSupport.signUp(mvc, "stat", "sta-terms");
        send(get(NOTICES), business.bearer(), null).andExpect(status().is4xxClientError());
        send(post(NOTICES), business.bearer(), incident("MINOR", true)).andExpect(status().is4xxClientError());
        send(get(NOTICES), null, null).andExpect(status().isUnauthorized());
        send(get(PUBLIC), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.overall").value("OPERATIONAL"))
                .andExpect(jsonPath("$.maintenanceLeadHours").value(72));

        // A draft incident is visible to staff only.
        String draft = send(post(NOTICES), staff, incident("MINOR", false)).andExpect(status().isCreated())
                .andExpect(header().exists("ETag")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(draft, "$.id");
        send(get(NOTICES), staff, null).andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.items[0].updates", hasSize(1)));
        send(get(PUBLIC), null, null).andExpect(jsonPath("$.active", hasSize(0)));

        // Publishing it makes the service degraded; a major one is an outage.
        String body = incident("MINOR", true).replace("\"kind\":\"INCIDENT\",", "");
        send(put(NOTICES + "/" + id).header("If-Match", "\"9\""), staff, body).andExpect(status().isConflict());
        send(put(NOTICES + "/" + id), staff, body).andExpect(status().isPreconditionRequired());
        send(put(NOTICES + "/" + id).header("If-Match", "\"1\""), staff, body).andExpect(status().isOk());
        send(get(PUBLIC), null, null).andExpect(jsonPath("$.overall").value("DEGRADED")).andExpect(jsonPath("$.active", hasSize(1)));
        send(put(NOTICES + "/" + id).header("If-Match", "\"2\""), staff, incident("MAJOR", true).replace("\"kind\":\"INCIDENT\",", ""))
                .andExpect(status().isOk());
        send(get(PUBLIC), null, null).andExpect(jsonPath("$.overall").value("OUTAGE"));

        // An update moves it along; resolving closes it and moves it to history. A resolved incident takes no more updates.
        send(post(NOTICES + "/" + id + "/updates").header("If-Match", "\"3\""), staff, "{\"state\":\"BOGUS\",\"message\":\"Fixed it.\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STATUS_STATE_INVALID"));
        send(post(NOTICES + "/" + id + "/updates").header("If-Match", "\"3\""), staff, "{\"state\":\"RESOLVED\",\"message\":\"Fixed it.\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RESOLVED")).andExpect(jsonPath("$.updates", hasSize(2)));
        send(get(PUBLIC), null, null).andExpect(jsonPath("$.overall").value("OPERATIONAL")).andExpect(jsonPath("$.active", hasSize(0)))
                .andExpect(jsonPath("$.history", hasSize(1)));
        send(post(NOTICES + "/" + id + "/updates").header("If-Match", "\"4\""), staff, "{\"state\":\"MONITORING\",\"message\":\"Again.\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STATUS_ALREADY_RESOLVED"));
    }

    @Test
    void plannedMaintenanceNeedsItsNoticePeriod() throws Exception {
        String staff = staff();
        // Too soon to publish, fine as a draft.
        send(post(NOTICES), staff, maintenance(24, true)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("STATUS_NOTICE_TOO_SHORT"));
        String ok = send(post(NOTICES), staff, maintenance(96, true)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(ok, "$.id");
        send(get(PUBLIC), null, null).andExpect(jsonPath("$.upcoming[?(@.id=='" + id + "')].phase").value("UPCOMING"));
        // Moving it earlier than the notice period is refused; ending before it starts is refused.
        Instant soon = Instant.now().plus(10, ChronoUnit.HOURS);
        send(put(NOTICES + "/" + id).header("If-Match", "\"1\""), staff, "{\"title\":\"Database upgrade\",\"impact\":\"MINOR\",\"startsAt\":\""
                + soon + "\",\"endsAt\":\"" + soon.plus(1, ChronoUnit.HOURS) + "\",\"published\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STATUS_NOTICE_TOO_SHORT"));
        send(put(NOTICES + "/" + id).header("If-Match", "\"1\""), staff, "{\"title\":\"Database upgrade\",\"impact\":\"MINOR\",\"startsAt\":\""
                + soon + "\",\"endsAt\":\"" + soon.minus(1, ChronoUnit.HOURS) + "\",\"published\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STATUS_SCHEDULE_ORDER"));
        // Cancelling moves it to history.
        send(post(NOTICES + "/" + id + "/updates").header("If-Match", "\"1\""), staff, "{\"state\":\"CANCELLED\",\"message\":\"Postponed.\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CANCELLED"));
        send(get(PUBLIC), null, null).andExpect(jsonPath("$.upcoming[?(@.id=='" + id + "')]", hasSize(0)));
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
