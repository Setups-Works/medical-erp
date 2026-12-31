package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup;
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
 * The business's bank accounts (ADM-02) on PostgreSQL 17: the number is encrypted at rest and never returned or
 * audited, IFSC fills or asks for the bank, duplicates are refused, versions, permissions and no leakage between
 * businesses. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.payment.vault.wrapping-keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "meno.payment.vault.key-id=k1"
})
@AutoConfigureMockMvc
class BankAccountIntegrationTest {

    private static final String URL = "/api/v1/bank-accounts";
    private static final String NUMBER = "123456789012";

    @BeforeEach
    void directory() {
        when(reference.ifsc(anyString())).thenReturn(Optional.empty());
        when(reference.ifsc("HDFC0001234")).thenReturn(Optional.of(new ReferenceLookup.Ifsc("HDFC0001234",
                "HDFC Bank", "Anna Nagar", "1 Test Road", "Chennai", "Chennai", "Tamil Nadu")));
    }

    private static String body(String holder, String ifsc, String bank, String branch, String number, String again) {
        return """
                {"holderName":"%s","ifsc":"%s","bankName":%s,"branchName":%s,"accountNumber":"%s",
                 "confirmAccountNumber":"%s"}""".formatted(holder, ifsc, bank == null ? null : "\"" + bank + "\"",
                branch == null ? null : "\"" + branch + "\"", number, again);
    }

    @Test
    void addedEncryptedAndOnlyTheLastFourComeBack() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bankadd", "items-terms");
        call(get(URL), owner.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        String created = call(post(URL), owner.bearer(),
                body("  Sri  Medicals ", "hdfc0001234", "Ignored", "Ignored", NUMBER, NUMBER))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.holderName").value("Sri Medicals"))
                .andExpect(jsonPath("$.ifsc").value("HDFC0001234")).andExpect(jsonPath("$.bankName").value("HDFC Bank"))
                .andExpect(jsonPath("$.branchName").value("Anna Nagar"))
                .andExpect(jsonPath("$.accountLast4").value("9012")).andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(created).doesNotContain(NUMBER);
        assertThat(call(get(URL), owner.bearer(), null).andReturn().getResponse().getContentAsString())
                .doesNotContain(NUMBER);

        Map<String, Object> row = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForMap(
                "select account_ciphertext, key_id from bank_account where tenant_id = ?", owner.tenantId()));
        assertThat(new String((byte[]) row.get("account_ciphertext"), java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain(NUMBER);
        assertThat(row.get("key_id")).isEqualTo("k1");
        String audit = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForList(
                "select * from audit_log where tenant_id = ?", owner.tenantId()).toString());
        assertThat(audit).contains("ending 9012").doesNotContain(NUMBER);

        // The same account again is refused; a different number with the same last four digits is fine.
        call(post(URL), owner.bearer(), body("Other", "HDFC0001234", null, null, NUMBER, NUMBER))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_BANK_ACCOUNT_TAKEN"));
        call(post(URL), owner.bearer(), body("Other", "HDFC0001234", null, null, "999999999012", "999999999012"))
                .andExpect(status().isCreated());
    }

    @Test
    void unknownIfscAsksForTheBankAndBadInputIsRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bankbad", "items-terms");
        call(post(URL), owner.bearer(), body("A", "ABCD0000001", null, null, NUMBER, NUMBER))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_BANK_NAME_REQUIRED"));
        call(post(URL), owner.bearer(), body("A", "ABCD0000001", "My Bank", "", NUMBER, NUMBER))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_BANK_BRANCH_REQUIRED"));
        call(post(URL), owner.bearer(), body("A", "ABCD0000001", "My Bank", "Main", NUMBER, NUMBER))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.bankName").value("My Bank"));

        call(post(URL), owner.bearer(), body("A", "HDFC0001234", null, null, "123456789012", "123456789013"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_BANK_NUMBER_MISMATCH"));
        for (String number : new String[] { "12345678", "1234567890123456789", "12345abc9012" }) {
            call(post(URL), owner.bearer(), body("A", "HDFC0001234", null, null, number, number))
                    .andExpect(status().isBadRequest());
        }
        call(post(URL), owner.bearer(), body("A", "HDFC1234567", null, null, NUMBER, NUMBER))
                .andExpect(status().isBadRequest());
        call(post(URL), owner.bearer(), body("", "HDFC0001234", null, null, NUMBER, NUMBER))
                .andExpect(status().isBadRequest());
    }

    @Test
    void renameAndSwitchOffWithAVersion() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bankedit", "items-terms");
        String id = add(owner);
        call(put(URL + "/" + id), owner.bearer(), "{\"holderName\":\"New name\",\"active\":false}")
                .andExpect(status().isPreconditionRequired());
        call(put(URL + "/" + id).header("If-Match", "\"0\""), owner.bearer(),
                "{\"holderName\":\"New name\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.holderName").value("New name")).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.accountLast4").value("9012")).andExpect(jsonPath("$.version").value(1));
        call(put(URL + "/" + id).header("If-Match", "\"0\""), owner.bearer(),
                "{\"holderName\":\"Again\",\"active\":true}").andExpect(status().isConflict());
        call(put(URL + "/" + id).header("If-Match", "\"1\""), owner.bearer(),
                "{\"holderName\":\"New name\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "banka", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bankb", "items-terms");
        String id = add(a);

        // Another business sees nothing and cannot change it; it may hold the same number itself.
        call(get(URL), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(put(URL + "/" + id).header("If-Match", "\"0\""), b.bearer(), "{\"holderName\":\"X\",\"active\":false}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT_BANK_NOT_FOUND"));
        add(b);
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].active").value(true));

        String accountant = staffBearer(a, "ACCOUNTANT");
        call(get(URL), accountant, null).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        call(post(URL), accountant, body("A", "HDFC0001234", null, null, "555555555555", "555555555555"))
                .andExpect(status().isForbidden());
        call(put(URL + "/" + id).header("If-Match", "\"0\""), accountant, "{\"holderName\":\"X\",\"active\":false}")
                .andExpect(status().isForbidden());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "INVENTORY_MANAGER" }) {
            call(get(URL), staffBearer(a, role), null).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private String add(SignedUp who) throws Exception {
        String res = call(post(URL), who.bearer(), body("Sri Medicals", "HDFC0001234", null, null, NUMBER, NUMBER))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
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
    ReferenceLookup reference;

    @MockitoBean
    EmailSender emailSender;
}
