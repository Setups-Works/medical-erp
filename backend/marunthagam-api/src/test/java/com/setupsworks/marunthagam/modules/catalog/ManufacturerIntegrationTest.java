package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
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
 * Manufacturer master (/masters/manufacturers, CAT-16) on PostgreSQL 17: companies that make, sell or do both, GSTIN
 * checks (format, PAN, check character, state) and one company per GSTIN, contact details, names unique ignoring case,
 * the brand and medicine counts, deactivation blocked by active brands, audit, permissions and cross-tenant isolation.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ManufacturerIntegrationTest {

    private static final String URL = "/api/v1/manufacturers";
    private static final String GSTIN_TN = "33ABCDE1234F1Z7";
    private static final String GSTIN_MH = "27ABCDE1234F1Z0";
    private static final String GSTIN_NO_STATE = "99ABCDE1234F1ZP";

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
    void companyRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mfrowner", "items-terms");

        String res = postJson(owner, ("{\"name\":\"  Alpha   Remedies Ltd \",\"manufacturer\":true,\"marketer\":false,"
                + "\"gstin\":\" 33abcde1234f1z7 \",\"contactPerson\":\"Asha Rao\",\"phone\":\"9876543210\","
                + "\"email\":\"Sales@Alpha.Example\",\"address\":\"12 Mill Road, Chennai\"}"))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Alpha Remedies Ltd")).andExpect(jsonPath("$.gstin").value(GSTIN_TN))
                .andExpect(jsonPath("$.email").value("sales@alpha.example")).andExpect(jsonPath("$.manufacturer").value(true))
                .andExpect(jsonPath("$.marketer").value(false)).andExpect(jsonPath("$.brandCount").value(0))
                .andExpect(jsonPath("$.itemCount").value(0)).andReturn().getResponse().getContentAsString();
        UUID alpha = UUID.fromString(JsonPath.read(res, "$.id"));
        UUID beta = UUID.fromString(JsonPath.read(postJson(owner, "{\"name\":\"Beta Marketing\",\"manufacturer\":false,\"marketer\":true}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.gstin").doesNotExist()).andReturn().getResponse()
                .getContentAsString(), "$.id"));

        // Name unique ignoring case; one GSTIN per company; at least one role.
        postJson(owner, "{\"name\":\"ALPHA REMEDIES LTD\",\"manufacturer\":true,\"marketer\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_MANUFACTURER_NAME_TAKEN"));
        postJson(owner, "{\"name\":\"Gamma\",\"manufacturer\":true,\"marketer\":false,\"gstin\":\"%s\"}".formatted(GSTIN_TN))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_GSTIN_TAKEN"));
        postJson(owner, "{\"name\":\"Gamma\",\"manufacturer\":false,\"marketer\":false}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_COMPANY_ROLE_REQUIRED"));

        // GSTIN checks: format (field error), check character, state code.
        postJson(owner, "{\"name\":\"G1\",\"manufacturer\":true,\"marketer\":false,\"gstin\":\"NOTAGSTIN\"}")
                .andExpect(status().isBadRequest());
        postJson(owner, "{\"name\":\"G2\",\"manufacturer\":true,\"marketer\":false,\"gstin\":\"33ABCDE1234F1Z8\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_GSTIN_INVALID"));
        postJson(owner, "{\"name\":\"G3\",\"manufacturer\":true,\"marketer\":false,\"gstin\":\"%s\"}".formatted(GSTIN_NO_STATE))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_GSTIN_STATE_UNKNOWN"));

        // Contact field limits.
        postJson(owner, "{\"name\":\"C1\",\"manufacturer\":true,\"marketer\":false,\"phone\":\"12345\"}").andExpect(status().isBadRequest());
        postJson(owner, "{\"name\":\"C2\",\"manufacturer\":true,\"marketer\":false,\"email\":\"not-an-email\"}").andExpect(status().isBadRequest());

        // Counts: a brand made by Alpha and sold by Beta, a medicine naming Alpha.
        brand(owner, "Dolo 650", alpha, beta, true);
        item(owner, "Dolo 650 Tablet", alpha);
        call(get(URL + "?q=alpha"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].brandCount").value(1)).andExpect(jsonPath("$.items[0].itemCount").value(1));
        call(get(URL + "?q=beta"), owner).andExpect(jsonPath("$.items[0].brandCount").value(1))
                .andExpect(jsonPath("$.items[0].itemCount").value(0));

        // List: search by GSTIN and contact person, role filter, status filter, paging, bad role.
        call(get(URL + "?q=33abcde"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=asha"), owner).andExpect(jsonPath("$.items[0].name").value("Alpha Remedies Ltd"));
        call(get(URL + "?role=MARKETER"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Beta Marketing"));
        call(get(URL + "?role=MANUFACTURER"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?role=OTHER"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));

        // Change under If-Match: add the marketer role, move the GSTIN, clear the phone. Unchanged save keeps the version.
        putJson(owner, alpha, 0, ("{\"name\":\"Alpha Remedies Ltd\",\"manufacturer\":true,\"marketer\":true,\"gstin\":\"%s\","
                + "\"contactPerson\":\"Asha Rao\",\"email\":\"sales@alpha.example\",\"address\":\"12 Mill Road, Chennai\"}")
                .formatted(GSTIN_MH)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.marketer").value(true)).andExpect(jsonPath("$.gstin").value(GSTIN_MH))
                .andExpect(jsonPath("$.phone").doesNotExist());
        putJson(owner, alpha, 1, ("{\"name\":\"Alpha Remedies Ltd\",\"manufacturer\":true,\"marketer\":true,\"gstin\":\"%s\","
                + "\"contactPerson\":\"Asha Rao\",\"email\":\"sales@alpha.example\",\"address\":\"12 Mill Road, Chennai\"}")
                .formatted(GSTIN_MH)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        putJson(owner, alpha, 0, "{\"name\":\"X\",\"manufacturer\":true,\"marketer\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(put(URL + "/" + alpha).header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\",\"manufacturer\":true,\"marketer\":false}")).andExpect(status().isPreconditionRequired());
        // The GSTIN Alpha gave up is free again.
        postJson(owner, "{\"name\":\"Delta\",\"manufacturer\":true,\"marketer\":false,\"gstin\":\"%s\"}".formatted(GSTIN_TN))
                .andExpect(status().isCreated());

        // Deactivation: blocked while an active brand uses the company, allowed once the brand is inactive.
        putJson(owner, beta, 0, "{\"name\":\"Beta Marketing\",\"manufacturer\":false,\"marketer\":true,\"active\":false}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_MANUFACTURER_HAS_ACTIVE_BRANDS"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update brand set is_active = false"));
        putJson(owner, beta, 0, "{\"name\":\"Beta Marketing\",\"manufacturer\":false,\"marketer\":true,\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));

        // Audit: one entry per real change; only changed values on update.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'MANUFACTURER'")).isEqualTo(5);
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'MANUFACTURER' and action = 'UPDATE' and entity_id = ?"
                        + " order by at limit 1", String.class, alpha.toString()));
        assertThat(after).contains(GSTIN_MH).contains("\"marketer\": true").doesNotContain("contactPerson");

        // The database holds the shape: no company without a role, no malformed GSTIN, one GSTIN per tenant.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update manufacturer set is_manufacturer = false, is_marketer = false where id = ?", alpha)))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update manufacturer set gstin = 'bad' where id = ?", alpha))).isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "mfrsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "mfrsb", "items-terms");
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, "{\"name\":\"Only A\",\"manufacturer\":true,\"marketer\":false,"
                + "\"gstin\":\"" + GSTIN_TN + "\"}").andReturn().getResponse().getContentAsString(), "$.id"));

        // Another tenant sees none of it, can't change it, and may reuse the name and the GSTIN for its own company.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        putJson(b, idA, 0, "{\"name\":\"Taken over\",\"manufacturer\":true,\"marketer\":false}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_MANUFACTURER_NOT_FOUND"));
        postJson(b, "{\"name\":\"Only A\",\"manufacturer\":true,\"marketer\":false,\"gstin\":\"%s\"}".formatted(GSTIN_TN))
                .andExpect(status().isCreated());

        // A billing operator (item.view only) can't read or change companies; an inventory manager can.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(URL).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\",\"manufacturer\":true,\"marketer\":false}")).andExpect(status().isForbidden());
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(post(URL).header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Crocin Labs\",\"manufacturer\":true,\"marketer\":false}")).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- helpers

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

    private void brand(SignedUp who, String name, UUID maker, UUID seller, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into brand (id, tenant_id, name, manufacturer_id, marketer_id, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?)""", Uuids.v7(), who.tenantId(), name, maker, seller, active, now, now));
    }

    private void item(SignedUp who, String name, UUID maker) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, manufacturer_id, created_at, updated_at) values (?, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), name, maker, now, now));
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
