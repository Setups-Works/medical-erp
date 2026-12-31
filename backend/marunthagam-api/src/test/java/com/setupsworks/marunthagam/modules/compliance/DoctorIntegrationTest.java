package com.setupsworks.marunthagam.modules.compliance;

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
 * Doctor master (/masters/doctors, PTY-05, PTY-32) on PostgreSQL 17: registration no. + council unique together,
 * address all-or-nothing, search and status filter, If-Match updates, audit, database constraints, permissions and
 * cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class DoctorIntegrationTest {

    private static final String URL = "/api/v1/doctors";
    private static final String FULL = """
            {"name":"  Dr.  Test  Anand ","qualification":"MBBS, MD","regNo":"TN 1001","councilState":"33",
             "specialisation":"General medicine","clinic":"Test Clinic","phone":"9876500001",
             "line1":"1 Test Street","line2":"","pincode":"600001","stateCode":"33","district":"Chennai",
             "city":"Chennai"}""";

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
    void doctorRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "docowner", "items-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.states[?(@.code == '33')].name").value("Tamil Nadu"));

        UUID anand = id(postJson(owner, FULL).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.name").value("Dr. Test Anand"))
                .andExpect(jsonPath("$.regNo").value("TN 1001"))
                .andExpect(jsonPath("$.councilStateName").value("Tamil Nadu"))
                .andExpect(jsonPath("$.line2").isEmpty()).andExpect(jsonPath("$.active").value(true)));
        UUID bala = id(postJson(owner, "{\"name\":\"Dr. Test Bala\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.regNo").isEmpty()).andExpect(jsonPath("$.stateName").isEmpty()));

        // Registration number + council are unique together, ignoring case and spaces.
        postJson(owner, "{\"name\":\"Dr. Copy\",\"regNo\":\"tn1001\",\"councilState\":\"33\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DOCTOR_REGISTRATION_TAKEN"))
                .andExpect(jsonPath("$.field").value("regNo"));
        postJson(owner, "{\"name\":\"Dr. Kerala\",\"regNo\":\"TN 1001\",\"councilState\":\"32\"}")
                .andExpect(status().isCreated());

        // Both or neither; an address is all-or-nothing; states come from the table.
        postJson(owner, "{\"name\":\"Dr. X\",\"regNo\":\"1\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.field").value("councilState"));
        postJson(owner, "{\"name\":\"Dr. X\",\"councilState\":\"33\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.field").value("regNo"));
        postJson(owner, "{\"name\":\"Dr. X\",\"city\":\"Chennai\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DOCTOR_ADDRESS_INCOMPLETE"))
                .andExpect(jsonPath("$.field").value("line1"));
        postJson(owner, "{\"name\":\"Dr. X\",\"regNo\":\"1\",\"councilState\":\"00\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_STATE_UNKNOWN"));

        // Field errors, all at once.
        postJson(owner, "{\"name\":\" \",\"phone\":\"12345\",\"pincode\":\"012345\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].message").value("Enter the doctor's name."))
                .andExpect(jsonPath("$.errors[?(@.field == 'phone')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'pincode')].message").value("Enter a 6-digit PIN code."));

        // Search over name, registration no., clinic and phone; wildcards are literal.
        call(get(URL + "?q=anand"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=tn 1001"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?q=test clinic"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=98765"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_SEARCH_TOO_SHORT"));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?page=2147483647&size=200"), owner).andExpect(jsonPath("$.items.length()").value(0));

        // Update under If-Match; an unchanged save keeps the version and writes no audit.
        String renamed = "{\"name\":\"Dr. Test Bala K\",\"active\":false}";
        putJson(owner, bala, 0, renamed).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.active").value(false));
        long audits = count(owner, "select count(*) from audit_log where entity_type = 'DOCTOR'");
        putJson(owner, bala, 1, renamed).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'DOCTOR'")).isEqualTo(audits)
                .isEqualTo(4);
        putJson(owner, bala, 0, renamed).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + bala).contentType(MediaType.APPLICATION_JSON).content(renamed), owner)
                .andExpect(status().isPreconditionRequired());
        putJson(owner, bala, 1, "{\"name\":\"Dr. Test Bala K\",\"regNo\":\"TN1001\",\"councilState\":\"33\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DOCTOR_REGISTRATION_TAKEN"));
        // A doctor keeps its own number on update.
        putJson(owner, anand, 0, FULL.replace("MBBS, MD", "MBBS")).andExpect(status().isOk());
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));

        // The database holds the rules too.
        for (String sql : new String[] {
                "update doctor set name = '  ' where id = ?",
                "update doctor set council_state = null where id = ?",
                "update doctor set city = null where id = ?",
                "update doctor set phone = '123' where id = ?",
                "update doctor set pincode = '012345' where id = ?" }) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                    () -> jdbc.update(sql, anand))).as(sql).isInstanceOf(Exception.class);
        }
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "docsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "docsb", "items-terms");
        UUID idA = id(postJson(a, FULL).andExpect(status().isCreated()));

        // Another tenant sees none of it, gets 404 on change, and may record the same registration itself.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=anand"), b).andExpect(jsonPath("$.totalItems").value(0));
        putJson(b, idA, 0, "{\"name\":\"Taken over\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DOCTOR_NOT_FOUND"));
        postJson(b, FULL).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));

        String pharmacist = staffBearer(a, "PHARMACIST");
        mvc.perform(post(URL).header("Authorization", pharmacist).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Dr. Test Chitra\"}")).andExpect(status().isCreated());
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Dr. No\"}")).andExpect(status().isForbidden());
            mvc.perform(put(URL + "/" + idA).header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Dr. No\"}"))
                    .andExpect(status().isForbidden());
            // The permission is checked before the body and the If-Match are looked at.
            mvc.perform(put(URL + "/" + idA).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\" \"}")).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
    }

    // ---------------------------------------------------------------- helpers

    private static UUID id(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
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
