package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Company profile (/admin/company) on PostgreSQL 17: read with options, change the business name, profile and the
 * main firm's legal name / address / contact, the locked registration, If-Match, no-op saves, every field rule,
 * audit, database constraint, permission and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=profile-terms"
})
@AutoConfigureMockMvc
class CompanyProfileIntegrationTest {

    private static final String URL = "/api/v1/company-profile";
    private static final String GSTIN = "33AAJCN0778N1ZZ";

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

    @Test
    void readAndChange() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "profileowner", "profile-terms");
        UUID firm = seedMainFirm(owner);

        // No main firm yet for a business that has not finished set-up is covered below; here it exists.
        String res = call(get(URL), owner).andExpect(status().isOk()).andExpect(header().exists("ETag"))
                .andExpect(jsonPath("$.firmId").value(firm.toString()))
                .andExpect(jsonPath("$.legalName").value("Test Medicals"))
                .andExpect(jsonPath("$.registrationTypeLabel").value("Regular"))
                .andExpect(jsonPath("$.gstin").value(GSTIN)).andExpect(jsonPath("$.stateName").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long v0 = ((Number) JsonPath.read(res, "$.version")).longValue();

        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.businessTypes[?(@.code == 'RETAIL')]").isNotEmpty())
                .andExpect(jsonPath("$.languages").isNotEmpty());

        // Changing needs If-Match.
        save(owner, null, body("Test Medicals Pvt", "RETAIL")).andExpect(status().isPreconditionRequired());

        // Business name, profile and the main firm's details change together; phone is stored as +91, e-mail lower-case.
        String saved = save(owner, v0, body("Test Medicals Pvt", "BOTH", "9876543210", "Shop@Example.TEST"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.businessName").value("Sample Pharmacy"))
                .andExpect(jsonPath("$.legalName").value("Test Medicals Pvt"))
                .andExpect(jsonPath("$.businessType").value("BOTH"))
                .andExpect(jsonPath("$.phone").value("+919876543210"))
                .andExpect(jsonPath("$.email").value("shop@example.test"))
                .andExpect(jsonPath("$.gstin").value(GSTIN)) // registration untouched
                .andReturn().getResponse().getContentAsString();
        long v1 = ((Number) JsonPath.read(saved, "$.version")).longValue();
        assertThat(v1).isGreaterThan(v0);
        assertThat(count(owner, "select count(*) from company where legal_name = 'Test Medicals Pvt'")).isEqualTo(1);

        // A stale version is refused; saving the same values again keeps the version and writes no audit entry.
        save(owner, v0, body("Test Medicals Pvt", "BOTH", "9876543210", "Shop@Example.TEST"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        long auditBefore = count(owner, "select count(*) from audit_log where action = 'UPDATE'");
        save(owner, v1, body("Test Medicals Pvt", "BOTH", "9876543210", "Shop@Example.TEST")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(v1));
        assertThat(count(owner, "select count(*) from audit_log where action = 'UPDATE'")).isEqualTo(auditBefore);

        // Every write is audited, tenant name under BUSINESS and the firm under COMPANY.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BUSINESS' and action = 'UPDATE'"))
                .isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COMPANY' and action = 'UPDATE'"))
                .isEqualTo(1);

        // Field rules: a bad option names its code, bad formats list every field.
        save(owner, v1, body("Test Medicals Pvt", "NOPE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_OPTION_INVALID"));
        save(owner, v1, "{\"businessName\":\"\",\"legalName\":\"\",\"pin\":\"1\",\"phone\":\"123\",\"email\":\"x\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));

        // The database holds the line too.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update tenant set name = '   ' where id = ?", owner.tenantId())))
                .isInstanceOf(Exception.class);
    }

    @Test
    void notFinishedSetUp() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "profilenew", "profile-terms");
        call(get(URL), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_COMPANY_NOT_FOUND"));
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "profilea", "profile-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "profileb", "profile-terms");
        seedMainFirm(a);
        UUID firmB = seedMainFirm(b, "29AAJCN0778N1ZO", "Other Medicals");

        // Each business sees and changes only its own profile.
        call(get(URL), a).andExpect(jsonPath("$.legalName").value("Test Medicals"));
        call(get(URL), b).andExpect(jsonPath("$.legalName").value("Other Medicals"))
                .andExpect(jsonPath("$.firmId").value(firmB.toString()));
        long vb = ((Number) JsonPath.read(call(get(URL), b).andReturn().getResponse().getContentAsString(), "$.version"))
                .longValue();
        save(b, vb, body("Changed By B", "RETAIL")).andExpect(status().isOk());
        call(get(URL), a).andExpect(jsonPath("$.legalName").value("Test Medicals"));
        assertThat(count(a, "select count(*) from company where legal_name = 'Changed By B'")).isZero();

        // Only the owner has the permissions: staff roles get 403 on every endpoint.
        for (String role : new String[] {"BRANCH_MANAGER", "PHARMACIST"}) {
            String staff = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", staff)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/options").header("Authorization", staff)).andExpect(status().isForbidden());
            mvc.perform(put(URL).header("Authorization", staff).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content(body("X", "RETAIL"))).andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private UUID seedMainFirm(SignedUp who) {
        return seedMainFirm(who, GSTIN, "Test Medicals");
    }

    private UUID seedMainFirm(SignedUp who, String gstin, String legalName) {
        UUID company = Uuids.v7();
        String state = gstin.substring(0, 2);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into company (id, tenant_id, is_primary, registration_type, gstin, legal_name, pan, address_line1,
                                     pin, city, state_code, created_at, updated_at)
                values (?, ?, true, 'REGULAR', ?, ?, 'AAJCN0778N', '1 Test Street', '600001', 'Chennai', ?, now(), now())""",
                company, who.tenantId(), gstin, legalName, state));
        return company;
    }

    private static String body(String legalName, String businessType) {
        return body(legalName, businessType, null, null);
    }

    private static String body(String legalName, String businessType, String phone, String email) {
        return """
                {"businessName":"Sample Pharmacy","businessType":"%s","branchCount":"ONE","catalogueSize":"UNDER_2000",
                 "currentSoftware":"NONE","language":"EN","legalName":"%s","addressLine1":"1 Test Street","pin":"600001",
                 "city":"Chennai"%s%s}""".formatted(businessType, legalName,
                phone == null ? "" : ",\"phone\":\"" + phone + "\"", email == null ? "" : ",\"email\":\"" + email + "\"");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions save(SignedUp who, Long version, String json) throws Exception {
        MockHttpServletRequestBuilder req = put(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (version != null) {
            req.header("If-Match", "\"" + version + "\"");
        }
        return call(req, who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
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
}
