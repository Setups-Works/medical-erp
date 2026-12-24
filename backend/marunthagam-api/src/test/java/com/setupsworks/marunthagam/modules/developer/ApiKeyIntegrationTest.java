package com.setupsworks.marunthagam.modules.developer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** API keys and the token endpoint (ADM-12) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ApiKeyIntegrationTest {

    private static final String CUSTOMERS = "/api/v1/customers";
    private static final String URL = "/api/v1/api-keys";
    private static final String KEY = "/api/v1/api-keys/{id}";
    private static final String RENEW = "/api/v1/api-keys/{id}/renew";
    private static final String REVOKE = "/api/v1/api-keys/{id}/revoke";
    private static final String TOKEN = "/api/v1/oauth/token";

    @Test
    void aKeyOpensOnlyItsScopesInItsOwnBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "keya", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "keyb", "items-terms");
        String made = call(post(URL), a.bearer(), "{\"name\":\"Web shop\",\"scopes\":[\"items.read\",\"stock.read\"]}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.key.status").value("ACTIVE")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.key.id");
        String clientId = JsonPath.read(made, "$.key.clientId");
        String secret = JsonPath.read(made, "$.secret");

        String bearer = token(clientId, secret);
        call(get("/api/v1/items"), bearer, null).andExpect(status().isOk());
        call(get("/api/v1/customers"), bearer, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("API_SCOPE_MISSING"));
        call(post("/api/v1/items"), bearer, "{}").andExpect(status().isForbidden());
        call(get(URL), bearer, null).andExpect(status().isForbidden());
        mvc.perform(post(TOKEN).contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "client_credentials")
                .param("client_id", clientId).param("client_secret", "wrong")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("invalid_client"));
        mvc.perform(post(TOKEN).contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "password"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("unsupported_grant_type"));

        // The other business neither sees nor changes it.
        call(get(URL), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        call(post(REVOKE, id), b.bearer(), null).andExpect(status().isNotFound());
        call(post(RENEW, id), b.bearer(), null).andExpect(status().isNotFound());
        call(put(KEY, id).header("If-Match", "\"0\""), b.bearer(), "{\"name\":\"x\",\"scopes\":[\"items.read\"]}").andExpect(status().isNotFound());

        // A new secret works, and so does the old one for a while.
        String renewed = JsonPath.read(call(post(RENEW, id), a.bearer(), null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.secret");
        token(clientId, renewed);
        token(clientId, secret);

        // Taking a scope away or revoking the key stops a token that was already given.
        call(put(KEY, id).header("If-Match", "\"1\""), a.bearer(), "{\"name\":\"Web shop\",\"scopes\":[\"stock.read\"],\"requestsPerMinute\":10}").andExpect(status().isOk());
        call(get("/api/v1/items"), bearer, null).andExpect(status().isForbidden());
        call(get("/api/v1/stock"), bearer, null).andExpect(status().isOk());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.items[0].calls").value(6)).andExpect(jsonPath("$.items[0].refused").value(4));
        call(post(REVOKE, id), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"));
        call(get("/api/v1/stock"), bearer, null).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("API_KEY_INACTIVE"));
    }

    @Test
    void refusesWhatIsNotValidAndLimitsTheRateAndTheAddress() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "keyc", "items-terms");
        call(post(URL), a.bearer(), "{\"name\":\"\",\"scopes\":[]}").andExpect(status().isBadRequest());
        call(post(URL), a.bearer(), "{\"name\":\"x\",\"scopes\":[\"all.read\"]}").andExpect(jsonPath("$.code").value("DEVELOPER_SCOPE_UNKNOWN"));
        call(post(URL), a.bearer(), "{\"name\":\"x\",\"scopes\":[\"items.read\"],\"allowedIps\":[\"example.com\"]}").andExpect(jsonPath("$.code").value("DEVELOPER_ADDRESS_INVALID"));
        call(post(URL), a.bearer(), "{\"name\":\"x\",\"scopes\":[\"items.read\"],\"expiresOn\":\"2020-01-01\"}").andExpect(jsonPath("$.code").value("DEVELOPER_EXPIRY_PAST"));
        call(post(URL), staffBearer(a, "BILLING_OPERATOR"), "{\"name\":\"x\",\"scopes\":[\"items.read\"]}").andExpect(status().isForbidden());

        String made = call(post(URL), a.bearer(), "{\"name\":\"Slow\",\"scopes\":[\"items.read\"],\"requestsPerMinute\":1}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(post(URL), a.bearer(), "{\"name\":\"slow\",\"scopes\":[\"items.read\"]}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DEVELOPER_KEY_NAME_TAKEN"));
        String bearer = token(JsonPath.read(made, "$.key.clientId"), JsonPath.read(made, "$.secret"));
        call(get("/api/v1/items"), bearer, null).andExpect(status().isOk());
        call(get("/api/v1/items"), bearer, null).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("API_RATE_LIMITED"));

        String far = call(post(URL), a.bearer(), "{\"name\":\"Far\",\"scopes\":[\"items.read\"],\"allowedIps\":[\"203.0.113.0/24\"]}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        mvc.perform(post(TOKEN).contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "client_credentials")
                .param("client_id", JsonPath.<String>read(far, "$.key.clientId")).param("client_secret", JsonPath.<String>read(far, "$.secret")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("unauthorized_client"));
    }

    @Test
    void aRepeatedWriteHappensOnce() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "keyd", "items-terms");
        String made = call(post(URL), a.bearer(), "{\"name\":\"Shop\",\"scopes\":[\"customers.write\",\"customers.read\"]}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String bearer = token(JsonPath.read(made, "$.key.clientId"), JsonPath.read(made, "$.secret"));
        String customer = customer("Sample Traders");
        String key = UUID.randomUUID().toString();
        String first = call(post(CUSTOMERS).header("Idempotency-Key", key), bearer, customer).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        call(post(CUSTOMERS).header("Idempotency-Key", key), bearer, customer).andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true")).andExpect(content().string(first));
        call(post(CUSTOMERS).header("Idempotency-Key", key), bearer, customer("Other Traders")).andExpect(status().is(422)).andExpect(jsonPath("$.code").value("API_IDEMPOTENCY_KEY_REUSED"));
        call(post(CUSTOMERS).header("Idempotency-Key", "short"), bearer, customer).andExpect(status().isBadRequest());
        // A refused call leaves the key free.
        String again = UUID.randomUUID().toString();
        call(post(CUSTOMERS).header("Idempotency-Key", again), bearer, "{\"name\":\"\"}").andExpect(status().isBadRequest());
        call(post(CUSTOMERS).header("Idempotency-Key", again), bearer, customer("Third Traders")).andExpect(status().isCreated());
        call(get(CUSTOMERS), bearer, null).andExpect(jsonPath("$.totalItems").value(2));

        call(get("/api/v1/developer/openapi"), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.paths['/api/v1/items'].post").exists());
        call(get("/api/v1/developer/openapi"), staffBearer(a, "BILLING_OPERATOR"), null).andExpect(status().isForbidden());
    }

    private static String customer(String name) {
        return """
                {"name":"%s","kind":"RETAILER","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Sample Person","email":"shop@example.test","mobile":"9876543210"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"600001","stateCode":"33","city":"Example City"}],
                 "licences":[{"kind":"DRUG","form":"20B","number":"DL-%s","validTo":"2030-12-31"}]}""".formatted(name, name.substring(0, 3).toUpperCase(java.util.Locale.ROOT));
    }

    private String token(String clientId, String secret) throws Exception {
        String res = mvc.perform(post(TOKEN).contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "client_credentials")
                .param("client_id", clientId).param("client_secret", secret)).andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value("Bearer")).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.access_token");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
