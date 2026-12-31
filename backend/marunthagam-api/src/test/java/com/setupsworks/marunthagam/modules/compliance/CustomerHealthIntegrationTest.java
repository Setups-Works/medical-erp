package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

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
    private static final String BODY = "{\"gender\":\"FEMALE\",\"birthYear\":1980,\"allergies\":\"" + NOTE
            + "\",\"consent\":true}";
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
    void theFullProfileNeedsConsentAndWithdrawingErasesIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "health4", "items-terms");
        String url = url(customer(owner));
        String profile = "{\"gender\":\"MALE\",\"birthDate\":\"1975-03-09\",\"chronicConditions\":\"Synthetic asthma\","
                + "\"regularDoctor\":\"Dr Synthetic Example\",\"abhaNumber\":\"12-3456-7890-1234\"";
        // The notice comes first: the status carries the wording, and nothing is kept without consent.
        call(get(url), owner.bearer(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.consentRecorded").value(false))
                .andExpect(jsonPath("$.consentText").value(org.hamcrest.Matchers.containsString("record my health details")))
                .andExpect(jsonPath("$.currentConsentVersion").value("V1"));
        call(put(url), owner.bearer(), profile + "}", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CONSENT_REQUIRED"));
        call(put(url), owner.bearer(), profile.replace("12-3456-7890-1234", "1234") + ",\"consent\":true}", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMPLIANCE_ABHA_INVALID"));
        call(put(url), owner.bearer(), profile + ",\"birthYear\":1980,\"consent\":true}", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMPLIANCE_BIRTH_DATE_INVALID"));
        call(put(url), owner.bearer(), profile + ",\"consent\":true}", null).andExpect(status().isOk());

        call(get(url), owner.bearer(), null, null).andExpect(jsonPath("$.consentRecorded").value(true))
                .andExpect(jsonPath("$.consentVersion").value("V1"));
        // The ABHA number is kept as 14 digits; the year comes from the date of birth; every read is logged.
        call(post(url + "/view"), owner.bearer(), PURPOSE, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.abhaNumber").value("12345678901234")).andExpect(jsonPath("$.birthYear").value(1975))
                .andExpect(jsonPath("$.birthDate").value("1975-03-09")).andExpect(jsonPath("$.regularDoctor").value("Dr Synthetic Example"))
                .andExpect(jsonPath("$.chronicConditions").value("Synthetic asthma")).andExpect(jsonPath("$.consentVersion").value("V1"));
        // Later saves don't ask again, and the audit trail has field names and never the values.
        call(put(url), owner.bearer(), profile + ",\"allergies\":\"Synthetic dust\"}", "\"0\"").andExpect(status().isOk());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            String audit = jdbc.queryForList("select * from audit_log where tenant_id = ?", owner.tenantId()).toString();
            assertThat(audit).contains("abhaNumber", "regularDoctor").doesNotContain("12345678901234", "Synthetic asthma",
                    "Dr Synthetic Example", "Synthetic dust");
            return null;
        });

        // Withdrawing consent erases the profile; the log of who looked stays.
        call(delete(url), owner.bearer(), null, null).andExpect(status().isNoContent());
        call(get(url), owner.bearer(), null, null).andExpect(jsonPath("$.recorded").value(false))
                .andExpect(jsonPath("$.consentRecorded").value(false));
        call(delete(url), owner.bearer(), null, null).andExpect(status().isNotFound());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from customer_health_access where tenant_id = ?", Integer.class,
                    owner.tenantId())).isEqualTo(1);
            return null;
        });
        String operator = staffBearer(owner, "BILLING_OPERATOR");
        call(delete(url), operator, null, null).andExpect(status().isForbidden());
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

    /** CMP-07: one open request per customer, decided once; completing it erases the health notes. */
    @Test
    void aDeletionRequestIsDecidedOnceAndErasesTheHealthNotes() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "health5", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "health6", "items-terms");
        String customer = customer(owner);
        call(put(url(customer)), owner.bearer(), BODY, null).andExpect(status().isOk());
        String base = "/api/v1/compliance/retention";
        String ask = "{\"customerId\":\"" + customer + "\",\"note\":\"  Asked at the counter \"}";

        call(post(base + "/requests"), stranger.bearer(), ask, null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_CUSTOMER_NOT_FOUND"));
        call(post(base + "/requests"), staffBearer(owner, "BILLING_OPERATOR"), ask, null).andExpect(status().isForbidden());
        String auditor = staffBearer(owner, "AUDITOR");
        call(post(base + "/requests"), auditor, ask, null).andExpect(status().isForbidden());

        // Two people record it at the same moment: one request, and the other is told it is already open.
        List<Integer> answers;
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var calls = java.util.Collections.nCopies(4, (java.util.concurrent.Callable<Integer>) () ->
                    call(post(base + "/requests"), owner.bearer(), ask, null).andReturn().getResponse().getStatus());
            answers = pool.invokeAll(calls).stream().map(r -> {
                try {
                    return r.get();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }).sorted().toList();
        }
        assertThat(answers).containsExactly(201, 409, 409, 409);

        String listed = call(get(base), auditor, null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.requests.length()").value(1)).andExpect(jsonPath("$.requests[0].status").value("OPEN"))
                .andExpect(jsonPath("$.requests[0].customerName").value("Synthetic Customer"))
                .andExpect(jsonPath("$.requests[0].note").value("Asked at the counter"))
                .andReturn().getResponse().getContentAsString();
        call(get(base), stranger.bearer(), null, null).andExpect(jsonPath("$.requests.length()").value(0));
        String decision = base + "/requests/" + JsonPath.read(listed, "$.requests[0].id") + "/decision";
        call(post(decision), owner.bearer(), "{\"done\":false,\"note\":\" \"}", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DELETION_REASON"));
        call(post(decision), stranger.bearer(), "{\"done\":true}", null).andExpect(status().isNotFound());
        call(post(decision), owner.bearer(), "{\"done\":true}", null).andExpect(status().isNoContent());
        call(post(decision), owner.bearer(), "{\"done\":true}", null).andExpect(status().isNotFound());
        call(get(url(customer)), owner.bearer(), null, null).andExpect(jsonPath("$.recorded").value(false));

        // Decided, so the customer may ask again; without health notes there is nothing to erase.
        call(post(base + "/requests"), owner.bearer(), ask, null).andExpect(status().isCreated());
        String again = call(get(base), owner.bearer(), null, null).andExpect(jsonPath("$.requests[0].status").value("OPEN"))
                .andExpect(jsonPath("$.requests[1].status").value("DONE")).andReturn().getResponse().getContentAsString();
        call(post(base + "/requests/" + JsonPath.read(again, "$.requests[0].id") + "/decision"), owner.bearer(),
                "{\"done\":false,\"note\":\"Bills must be kept\"}", null).andExpect(status().isNoContent());
        call(get(base), owner.bearer(), null, null).andExpect(jsonPath("$.requests[?(@.status=='REFUSED')].decisionNote").value("Bills must be kept"));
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
