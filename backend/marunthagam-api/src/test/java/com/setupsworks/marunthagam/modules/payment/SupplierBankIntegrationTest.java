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
 * A supplier's bank account (PTY-01) on PostgreSQL 17: encrypted at rest, never returned or audited, replaced only with
 * the version shown, permissions, and nothing visible to another business. Synthetic data only.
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
class SupplierBankIntegrationTest {

    private static final String PATH = "/api/v1/suppliers/{supplierId}/bank-account";
    private static final String NUMBER = "123456789012";
    private static final String OTHER_NUMBER = "987654321098";

    @BeforeEach
    void directory() {
        when(reference.ifsc(anyString())).thenReturn(Optional.empty());
        when(reference.ifsc("HDFC0001234")).thenReturn(Optional.of(new ReferenceLookup.Ifsc("HDFC0001234",
                "HDFC Bank", "Anna Nagar", "1 Test Road", "Chennai", "Chennai", "Tamil Nadu")));
    }

    @Test
    void addedEncryptedThenReplacedOnlyWithTheShownVersion() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "supbank", "items-terms");
        String url = url(supplier(owner));
        call(get(url), owner.bearer(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.account").doesNotExist());

        String created = call(put(url), owner.bearer(), body("HDFC0001234", NUMBER, NUMBER), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.account.bankName").value("HDFC Bank"))
                .andExpect(jsonPath("$.account.accountLast4").value("9012"))
                .andExpect(jsonPath("$.account.version").value(0))
                .andReturn().getResponse().getContentAsString();
        assertThat(created).doesNotContain(NUMBER);

        Map<String, Object> row = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForMap(
                "select account_ciphertext from party_bank_account where tenant_id = ?", owner.tenantId()));
        assertThat(new String((byte[]) row.get("account_ciphertext"), java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain(NUMBER);

        // Replacing without (or with a stale) version is refused.
        call(put(url), owner.bearer(), body("HDFC0001234", OTHER_NUMBER, OTHER_NUMBER), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(url), owner.bearer(), body("HDFC0001234", OTHER_NUMBER, OTHER_NUMBER), "\"0\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.account.accountLast4").value("1098"))
                .andExpect(jsonPath("$.account.version").value(1));

        String audit = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForList(
                "select * from audit_log where tenant_id = ?", owner.tenantId()).toString());
        assertThat(audit).contains("ending 9012", "ending 1098").doesNotContain(NUMBER, OTHER_NUMBER);

        call(put(url), owner.bearer(), body("HDFC0001234", NUMBER, OTHER_NUMBER), "\"1\"")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_BANK_NUMBER_MISMATCH"));
    }

    @Test
    void permissionsAndAnotherBusinessSeesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "supbank2", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "supbank3", "items-terms");
        String url = url(supplier(owner));
        call(put(url), owner.bearer(), body("HDFC0001234", NUMBER, NUMBER), null).andExpect(status().isOk());

        call(get(url), stranger.bearer(), null, null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_SUPPLIER_NOT_FOUND"));
        call(put(url), stranger.bearer(), body("HDFC0001234", OTHER_NUMBER, OTHER_NUMBER), "\"0\"")
                .andExpect(status().isNotFound());

        // A billing operator can't change the account.
        call(put(url), staffBearer(owner, "BILLING_OPERATOR"), body("HDFC0001234", OTHER_NUMBER, OTHER_NUMBER), "\"0\"")
                .andExpect(status().isForbidden());
    }

    private static String url(String supplierId) {
        return PATH.replace("{supplierId}", supplierId);
    }

    private static String body(String ifsc, String number, String again) {
        return """
                {"holderName":"Alpha Distributors","ifsc":"%s","accountNumber":"%s","confirmAccountNumber":"%s"}"""
                .formatted(ifsc, number, again);
    }

    private String supplier(SignedUp who) throws Exception {
        String body = """
                {"name":"Alpha Distributors","kind":"DISTRIBUTOR","registrationType":"UNREGISTERED","creditDays":30,
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","mobile":"9876543210"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}],
                 "licences":[]}""";
        String res = call(post("/api/v1/suppliers"), who.bearer(), body, null).andExpect(status().isCreated())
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
    ReferenceLookup reference;

    @MockitoBean
    EmailSender emailSender;
}
