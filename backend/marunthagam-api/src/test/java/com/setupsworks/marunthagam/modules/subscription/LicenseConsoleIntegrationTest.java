package com.setupsworks.marunthagam.modules.subscription;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;

/** License console (LIC-02, LIC-08): issue once, activate, change with a reason, and keep tenants and staff apart. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=console-terms",
        "meno.rate-limit.enabled=false",
        // 32 bytes of 0x2a, base64: a test pepper, not a real one.
        "meno.subscription.license.key-pepper=KioqKioqKioqKioqKioqKioqKioqKioqKioqKioqKio=",
        "meno.platform.bootstrap.email=console@platform.test",
        "meno.platform.bootstrap.full-name=Test Admin",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class LicenseConsoleIntegrationTest {

    private static final String URL = "/api/v1/platform/licenses";
    private static final String PLAN = """
            {"code":"SUB_TEST_PLAN","name":"Test plan","edition":"RETAIL","maxUsers":2,"maxBranches":1,
             "features":[],"durationMonths":12,"graceDays":15,"listPrice":"1000","active":true,"validFrom":"2020-01-01"}""";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void staffIssueAKeyOnceAndManageTheLicenceItActivates() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "consola", "console-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "consolb", "console-terms");
        String staff = "Bearer " + JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"console@platform.test\",\"password\":\"platform-pass-123\"}")
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        String planId = JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/plans"), staff, PLAN)
                .andReturn().getResponse().getContentAsString(), "$.id");

        String body = "{\"buyerName\":\"Ravi Medicals\",\"buyerEmail\":\"ravi@buyer.test\",\"planId\":\"" + planId + "\"}";
        UUID replay = UUID.randomUUID();
        String issued = send(MockMvcRequestBuilders.post(URL).header("Idempotency-Key", replay), staff, body)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String key = JsonPath.read(issued, "$.key");
        String id = JsonPath.read(issued, "$.licence.id");
        send(MockMvcRequestBuilders.post(URL).header("Idempotency-Key", replay), staff, body)
                .andExpect(jsonPath("$.licence.id").value(id)).andExpect(jsonPath("$.key").doesNotExist());

        send(MockMvcRequestBuilders.post("/api/v1/license/activate"), a.bearer(), "{\"licenseKey\":\"" + key + "\"}")
                .andExpect(status().isOk());
        send(MockMvcRequestBuilders.get(URL + "/" + id), staff, null).andExpect(jsonPath("$.licence.status").value("ACTIVE"))
                .andExpect(jsonPath("$.events.length()").value(2));

        String reason = "{\"reason\":\"Payment dispute\"}";
        send(MockMvcRequestBuilders.post(URL + "/" + id + "/suspend").header("If-Match", "\"0\""), staff, reason)
                .andExpect(status().isConflict());
        send(MockMvcRequestBuilders.post(URL + "/" + id + "/suspend").header("If-Match", "\"1\""), staff, reason)
                .andExpect(status().isOk()).andExpect(jsonPath("$.licence.status").value("SUSPENDED"));
        send(MockMvcRequestBuilders.post(URL + "/" + id + "/transfer").header("If-Match", "\"2\""), staff,
                "{\"tenantId\":\"" + b.tenantId() + "\",\"reason\":\"Sold the shop\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.licence.tenantId").value(b.tenantId().toString()));

        // LIC-11: nothing is invoiced until staff type Marunthagam's details; a replay gives the same invoice.
        String invoicesUrl = URL + "/" + id + "/invoices";
        String raise = "{\"amount\":\"1000\",\"buyerAddress\":\"12 Market Road\",\"buyerStateCode\":\"29\"}";
        send(MockMvcRequestBuilders.post(invoicesUrl).header("Idempotency-Key", UUID.randomUUID()), staff, raise)
                .andExpect(status().isConflict());
        send(MockMvcRequestBuilders.put("/api/v1/platform/billing-profile"), staff,
                "{\"legalName\":\"Test Seller\",\"address\":\"1 Test Street\",\"gstin\":\"29ABCDE1234F1ZW\",\"sacCode\":\"997331\",\"gstRate\":\"18\",\"invoicePrefix\":\"MN\",\"creditPrefix\":\"CN\"}")
                .andExpect(status().isOk());
        UUID once = UUID.randomUUID();
        String invoice = send(MockMvcRequestBuilders.post(invoicesUrl).header("Idempotency-Key", once), staff, raise)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.cgst").value("90.0000"))
                .andReturn().getResponse().getContentAsString();
        String invoiceId = JsonPath.read(invoice, "$.id");
        send(MockMvcRequestBuilders.post(invoicesUrl).header("Idempotency-Key", once), staff, raise)
                .andExpect(jsonPath("$.id").value(invoiceId));
        send(MockMvcRequestBuilders.post("/api/v1/platform/license-invoices/" + invoiceId + "/credit-note")
                .header("Idempotency-Key", UUID.randomUUID()), staff, "{\"reason\":\"Raised twice\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("CREDIT_NOTE"));
        send(MockMvcRequestBuilders.get(invoicesUrl), a.bearer(), null).andExpect(status().is4xxClientError());

        // LIC-11: another state is charged IGST.
        send(MockMvcRequestBuilders.post(invoicesUrl).header("Idempotency-Key", UUID.randomUUID()), staff,
                raise.replace("\"29\"", "\"33\""))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.igst").value("180.0000"))
                .andExpect(jsonPath("$.cgst").value("0.0000"));

        // LIC-08: the other changes, and the list filters, on a second licence.
        String second = send(MockMvcRequestBuilders.post(URL).header("Idempotency-Key", UUID.randomUUID()), staff,
                "{\"buyerName\":\"Meena Stores\",\"buyerEmail\":\"meena@buyer.test\",\"planId\":\"" + planId + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String one = URL + "/" + JsonPath.<String>read(second, "$.licence.id");
        String later = java.time.LocalDate.now().plusYears(3).toString();
        send(MockMvcRequestBuilders.post(one + "/extend").header("If-Match", "\"0\""), staff,
                "{\"expiresAt\":\"" + later + "\",\"reason\":\"Renewed\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.licence.expiresAt").value(later));
        send(MockMvcRequestBuilders.post(one + "/change-plan").header("If-Match", "\"1\""), staff,
                "{\"planId\":\"" + planId + "\",\"reason\":\"Same plan again\"}").andExpect(status().isOk());
        send(MockMvcRequestBuilders.post(one + "/reissue-key").header("If-Match", "\"2\""), staff,
                "{\"reason\":\"Key lost\"}").andExpect(status().isOk()).andExpect(jsonPath("$.key").isNotEmpty());
        send(MockMvcRequestBuilders.post(one + "/resume").header("If-Match", "\"3\""), staff, "{\"reason\":\"Paid\"}")
                .andExpect(status().isConflict());
        send(MockMvcRequestBuilders.post(one + "/revoke").header("If-Match", "\"3\""), staff, "{\"reason\":\"Refunded\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.licence.status").value("REVOKED"));
        send(MockMvcRequestBuilders.post(one + "/revoke").header("If-Match", "\"4\""), staff, "{\"reason\":\"Again\"}")
                .andExpect(status().isConflict());
        send(MockMvcRequestBuilders.get(URL + "?status=REVOKED&q=meena&planId=" + planId), staff, null)
                .andExpect(jsonPath("$.totalItems").value(1));
        send(MockMvcRequestBuilders.get(URL + "?expiringBefore=2000-01-01"), staff, null)
                .andExpect(jsonPath("$.totalItems").value(0));

        // Resume an active licence that was suspended.
        send(MockMvcRequestBuilders.post(URL + "/" + id + "/resume").header("If-Match", "\"3\""), staff,
                "{\"reason\":\"Settled\"}").andExpect(status().isOk()).andExpect(jsonPath("$.licence.status").value("ACTIVE"));

        // Boundaries: each refusal names the field it belongs to.
        String bad = "{\"buyerName\":\"Ravi\",\"buyerEmail\":\"ravi@buyer.test\",\"planId\":\"" + planId + "\"";
        for (String[] c : new String[][] { { ",\"maxUsers\":0}", "maxUsers" }, { ",\"buyerPhone\":\"12345\"}", "buyerPhone" },
                { ",\"buyerGstin\":\"NOTAGSTIN\"}", "buyerGstin" }, { ",\"trial\":true}", "expiresAt" },
                { ",\"expiresAt\":\"2000-01-01\"}", "expiresAt" } }) {
            send(MockMvcRequestBuilders.post(URL).header("Idempotency-Key", UUID.randomUUID()), staff, bad + c[0])
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value(c[1]));
        }
        send(MockMvcRequestBuilders.post(URL), staff, body).andExpect(status().is4xxClientError());
        for (String amount : new String[] { "0", "-1", "1.001" }) {
            send(MockMvcRequestBuilders.post(invoicesUrl).header("Idempotency-Key", UUID.randomUUID()), staff,
                    raise.replace("\"1000\"", "\"" + amount + "\""))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("amount"));
        }

        // Permission: staff without the licence permissions are refused. Put back, since the database is shared.
        var held = TenantContext.callAsSystem(() -> jdbc.queryForList(
                "select user_id, permission_code from platform_user_permission where permission_code like 'platform.license.%'"));
        TenantContext.callAsSystem(() -> jdbc.update(
                "delete from platform_user_permission where permission_code like 'platform.license.%'"));
        // Permissions travel in the token, so sign in again to get one without them.
        staff = "Bearer " + JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"console@platform.test\",\"password\":\"platform-pass-123\"}")
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        send(MockMvcRequestBuilders.get(URL), staff, null).andExpect(status().isForbidden());
        send(MockMvcRequestBuilders.post(URL).header("Idempotency-Key", UUID.randomUUID()), staff, body)
                .andExpect(status().isForbidden());
        for (var row : held) {
            TenantContext.callAsSystem(() -> jdbc.update(
                    "insert into platform_user_permission (user_id, permission_code) values (?, ?)",
                    row.get("user_id"), row.get("permission_code")));
        }

        // A business's token never reaches the staff endpoints.
        for (String token : new String[] { a.bearer(), b.bearer() }) {
            send(MockMvcRequestBuilders.get(URL), token, null).andExpect(status().is4xxClientError());
            send(MockMvcRequestBuilders.get(URL + "/" + id), token, null).andExpect(status().is4xxClientError());
        }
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
