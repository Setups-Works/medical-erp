package com.setupsworks.marunthagam.modules.subscription;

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
 * A business's plan (PLT-14) and suspend / resume (PLT-15) on PostgreSQL 17: staff put a business on a plan, the plan's
 * user limit stops that business only, a suspended business is refused at once (sign-in and an already issued token)
 * and comes back on resume, and a business's token never reaches the staff endpoints. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sub-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Subs@Platform.test",
        "meno.platform.bootstrap.full-name=Test Admin",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class SubscriptionAndSuspensionIntegrationTest {

    private static final String CUSTOMERS = "/api/v1/platform/customers/";
    private static final String COMPANY = """
            {"registrationType":"REGULAR","gstin":"33ABCDE1234F1Z7","legalName":"Sub Medicals Private Limited",
             "pan":"ABCDE1234F","addressLine1":"1 Test Street","pin":"600001","city":"Chennai","stateCode":"33"}""";
    private static final String PLAN = """
            {"code":"SUB_TEST_PLAN","name":"Test plan","edition":"RETAIL","maxUsers":2,"maxBranches":1,
             "features":[],"durationMonths":12,"graceDays":15,"listPrice":"1000","active":true,"validFrom":"2020-01-01"}""";

    @Autowired
    MockMvc mvc;

    @Test
    void planLimitsAndSuspensionAreEnforcedPerBusiness() throws Exception {
        String staff = "Bearer " + JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"subs@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
        SignedUp a = CrossTenantSupport.signUp(mvc, "suba", "sub-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "subb", "sub-terms");
        String branchA = headOffice(a);
        String branchB = headOffice(b);
        String planId = JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/plans"), staff, PLAN)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String urlA = CUSTOMERS + a.tenantId() + "/subscription";

        // No plan yet: nothing is limited; usage is counted.
        send(MockMvcRequestBuilders.get(urlA), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription").doesNotExist()).andExpect(jsonPath("$.usage.users").value(1))
                .andExpect(jsonPath("$.usage.branches").value(1));
        send(MockMvcRequestBuilders.get(CUSTOMERS + java.util.UUID.randomUUID() + "/subscription"), staff, null)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PLATFORM_TENANT_NOT_FOUND"));

        // Business A goes on the plan; its limits are copied and the end date follows the plan's duration.
        send(MockMvcRequestBuilders.put(urlA), staff, "{\"planId\":\"" + planId + "\",\"startsOn\":\"2027-04-01\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.subscription.planCode").value("SUB_TEST_PLAN"))
                .andExpect(jsonPath("$.subscription.maxUsers").value(2))
                .andExpect(jsonPath("$.subscription.endsOn").value("2028-04-01"))
                .andExpect(jsonPath("$.subscription.version").value(0));
        send(MockMvcRequestBuilders.put(urlA), staff, "{\"planId\":\"" + planId + "\",\"trial\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SUBSCRIPTION_DATES_INVALID"));
        send(MockMvcRequestBuilders.put(urlA).header("If-Match", "\"7\""), staff, "{\"planId\":\"" + planId + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        send(MockMvcRequestBuilders.put(urlA).header("If-Match", "\"0\""), staff,
                "{\"planId\":\"" + planId + "\",\"startsOn\":\"2027-04-01\",\"trial\":true,\"endsOn\":\"2027-04-15\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.subscription.trial").value(true))
                .andExpect(jsonPath("$.subscription.version").value(1));

        // A's plan allows 2 users and 1 branch: the owner is one, so one invitation fits and the next does not.
        send(MockMvcRequestBuilders.post("/api/v1/team/invitations"), a.bearer(), invite("one", branchA))
                .andExpect(status().isCreated());
        send(MockMvcRequestBuilders.post("/api/v1/team/invitations"), a.bearer(), invite("two", branchA))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUBSCRIPTION_LIMIT_REACHED"));
        send(MockMvcRequestBuilders.post("/api/v1/onboarding/branches"), a.bearer(), """
                {"name":"Second","code":"S2","addressLine1":"2 Test Street","pin":"600001","city":"Chennai",
                 "stateCode":"33"}""").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_LIMIT_REACHED"));
        // Business B has no plan, so A's limits never touch it.
        send(MockMvcRequestBuilders.post("/api/v1/team/invitations"), b.bearer(), invite("one", branchB))
                .andExpect(status().isCreated());
        send(MockMvcRequestBuilders.post("/api/v1/team/invitations"), b.bearer(), invite("two", branchB))
                .andExpect(status().isCreated());

        // Suspend A: the token it already holds stops working at once, sign-in is refused, B is untouched.
        String suspend = CUSTOMERS + a.tenantId() + "/suspend";
        send(MockMvcRequestBuilders.post(suspend), staff, "{\"reason\":\"x\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLATFORM_CUSTOMER_REASON_INVALID"));
        send(MockMvcRequestBuilders.post(suspend), staff, "{\"reason\":\"Payment dispute\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.suspensionReason").value("Payment dispute"));
        send(MockMvcRequestBuilders.post(suspend), staff, "{\"reason\":\"Payment dispute\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_CUSTOMER_ALREADY_SUSPENDED"));
        send(MockMvcRequestBuilders.get("/api/v1/team/invitations"), a.bearer(), null)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("TENANT_SUSPENDED"));
        send(MockMvcRequestBuilders.post("/api/v1/auth/login"), null,
                "{\"identifier\":\"" + a.email() + "\",\"password\":\"tenant-pass-123\"}")
                .andExpect(status().isForbidden());
        send(MockMvcRequestBuilders.get("/api/v1/team/invitations"), b.bearer(), null).andExpect(status().isOk());
        send(MockMvcRequestBuilders.get("/api/v1/platform/customers?status=SUSPENDED&q=suba"), staff, null)
                .andExpect(jsonPath("$.total").value(1));

        // Resume brings everything back.
        String resume = CUSTOMERS + a.tenantId() + "/resume";
        send(MockMvcRequestBuilders.post(CUSTOMERS + b.tenantId() + "/resume"), staff, "{\"reason\":\"Checked\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLATFORM_CUSTOMER_NOT_SUSPENDED"));
        send(MockMvcRequestBuilders.post(resume), staff, "{\"reason\":\"Paid\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.suspensionReason").doesNotExist());
        send(MockMvcRequestBuilders.get("/api/v1/team/invitations"), a.bearer(), null).andExpect(status().isOk());
        send(MockMvcRequestBuilders.post("/api/v1/auth/login"), null,
                "{\"identifier\":\"" + a.email() + "\",\"password\":\"tenant-pass-123\"}").andExpect(status().isOk());

        // A business's token never works on the staff endpoints, whichever business it is.
        for (SignedUp who : new SignedUp[] { a, b }) {
            send(MockMvcRequestBuilders.get(urlA), who.bearer(), null).andExpect(status().is4xxClientError());
            send(MockMvcRequestBuilders.put(urlA), who.bearer(), "{\"planId\":\"" + planId + "\"}")
                    .andExpect(status().is4xxClientError());
            send(MockMvcRequestBuilders.post(suspend), who.bearer(), "{\"reason\":\"Because\"}")
                    .andExpect(status().is4xxClientError());
            send(MockMvcRequestBuilders.post(resume), who.bearer(), "{\"reason\":\"Because\"}")
                    .andExpect(status().is4xxClientError());
        }
        send(MockMvcRequestBuilders.get(urlA), null, null).andExpect(status().isUnauthorized());
    }

    private String headOffice(SignedUp owner) throws Exception {
        send(MockMvcRequestBuilders.put("/api/v1/onboarding/business"), owner.bearer(), """
                {"businessType":"RETAIL","branchCount":"ONE","catalogueSize":"UNDER_2000","currentSoftware":"NONE",
                 "language":"EN"}""").andExpect(status().isOk());
        send(MockMvcRequestBuilders.put("/api/v1/onboarding/company"), owner.bearer(), COMPANY)
                .andExpect(status().isOk());
        String json = send(MockMvcRequestBuilders.post("/api/v1/onboarding/branches"), owner.bearer(), """
                {"name":"Main shop","code":"HO","addressLine1":"1 Test Street","pin":"600001","city":"Chennai",
                 "stateCode":"33"}""").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private static String invite(String name, String branchId) {
        return """
                {"fullName":"%s","email":"%s-%s@sub.test","mobile":"","roleCode":"PHARMACIST","branchIds":["%s"]}"""
                .formatted(name, name, java.util.UUID.randomUUID(), branchId);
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
