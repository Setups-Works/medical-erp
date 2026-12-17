package com.setupsworks.meno.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.meno.modules.identity.domain.AppUser;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * A retail customer's health notes (PTY-02) on PostgreSQL 17: encrypted at rest, absent from the audit trail, every read
 * logged with its purpose, versions, permissions and nothing visible to another business. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class CustomerHealthIntegrationTest {

    private static final String PATH = "/api/v1/customers/{customerId}/health";
    private static final String NOTE = "Synthetic penicillin allergy";
    private static final String BODY = "{\"gender\":\"FEMALE\",\"birthYear\":1980,\"allergies\":\"" + NOTE + "\"}";
    private static final String PURPOSE = "{\"purpose\":\"DISPENSING\"}";

    @Test
    void savedEncryptedReadWithAPurposeAndNeverAudited() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "health1", "items-terms");
        String url = url(customer(owner));
        call(get(url), owner.bearer(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.recorded").value(false))
                .andExpect(jsonPath("$.genders.length()").value(3));

        call(put(url), owner.bearer(), BODY, null).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        call(post(url + "/view"), owner.bearer(), PURPOSE, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.allergies").value(NOTE)).andExpect(jsonPath("$.birthYear").value(1980));
        call(post(url + "/view"), owner.bearer(), "{}", null).andExpect(status().isBadRequest());

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            byte[] stored = jdbc.queryForObject("select payload_ciphertext from customer_health where tenant_id = ?",
                    byte[].class, owner.tenantId());
            assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(NOTE);
            assertThat(jdbc.queryForObject("select count(*) from customer_health_access where tenant_id = ? and purpose = 'DISPENSING'",
                    Integer.class, owner.tenantId())).isEqualTo(1);
            assertThat(jdbc.queryForList("select * from audit_log where tenant_id = ?", owner.tenantId()).toString())
                    .contains("allergies").doesNotContain(NOTE, "FEMALE");
            return null;
        });

        call(put(url), owner.bearer(), BODY, null).andExpect(status().isConflict());
        call(put(url), owner.bearer(), "{\"gender\":\"NOPE\"}", "\"0\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_GENDER_INVALID"));
        call(put(url), owner.bearer(), "{\"birthYear\":1800}", "\"0\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BIRTH_YEAR_INVALID"));
    }

    @Test
    void permissionsAndAnotherBusinessSeesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "health2", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "health3", "items-terms");
        String url = url(customer(owner));
        call(put(url), owner.bearer(), BODY, null).andExpect(status().isOk());

        call(get(url), stranger.bearer(), null, null).andExpect(status().isNotFound());
        call(post(url + "/view"), stranger.bearer(), PURPOSE, null).andExpect(status().isNotFound());
        call(put(url), stranger.bearer(), BODY, "\"0\"").andExpect(status().isNotFound());

        String operator = staffBearer(owner, "BILLING_OPERATOR");
        call(post(url + "/view"), operator, PURPOSE, null).andExpect(status().isForbidden());
        call(put(url), operator, BODY, "\"0\"").andExpect(status().isForbidden());
    }

    private static String url(String customerId) {
        return PATH.replace("{customerId}", customerId);
    }

    private String customer(SignedUp who) throws Exception {
        String body = """
                {"name":"Synthetic Customer","kind":"RETAIL","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Synthetic Customer","mobile":"9876543210"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}],
                 "licences":[]}""";
        String res = call(post("/api/v1/customers"), who.bearer(), body, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String body, String ifMatch)
            throws Exception {
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
