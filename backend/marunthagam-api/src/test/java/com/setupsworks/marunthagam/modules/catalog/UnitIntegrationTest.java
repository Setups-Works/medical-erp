package com.setupsworks.marunthagam.modules.catalog;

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
 * Unit master (/masters/units, CAT-17) on PostgreSQL 17: codes stored upper-case and unique in any case, names unique
 * ignoring case and spacing, the list search and status filter, If-Match updates, unchanged saves writing nothing,
 * field errors all at once, audit, permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class UnitIntegrationTest {

    private static final String URL = "/api/v1/units";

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
    void unitRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "unitowner", "items-terms");

        // Nothing is seeded: a new pharmacy starts with no units.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        // Create: code trimmed and upper-cased, name spaces tidied, active by default, version 0.
        String res = postJson(owner, "{\"code\":\" tab \",\"name\":\"  Tablet  \",\"allowsDecimal\":false}")
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.code").value("TAB")).andExpect(jsonPath("$.name").value("Tablet"))
                .andExpect(jsonPath("$.allowsDecimal").value(false)).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.updatedAt").exists())
                .andReturn().getResponse().getContentAsString();
        UUID tab = UUID.fromString(JsonPath.read(res, "$.id"));
        UUID ml = UUID.fromString(JsonPath.read(postJson(owner, "{\"code\":\"ML\",\"name\":\"Millilitre\",\"allowsDecimal\":true}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.allowsDecimal").value(true))
                .andReturn().getResponse().getContentAsString(), "$.id"));
        postJson(owner, "{\"code\":\"STRIP\",\"name\":\"Strip of tablets\",\"allowsDecimal\":false}").andExpect(status().isCreated());

        // Code unique in any case; name unique ignoring case and extra spaces; the code is checked first.
        postJson(owner, "{\"code\":\"Tab\",\"name\":\"Another\",\"allowsDecimal\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_UNIT_CODE_TAKEN"));
        postJson(owner, "{\"code\":\"TB\",\"name\":\" TABLET \",\"allowsDecimal\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_UNIT_NAME_TAKEN"));
        postJson(owner, "{\"code\":\"tab\",\"name\":\"tablet\",\"allowsDecimal\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_UNIT_CODE_TAKEN"));

        // Field errors, all at once: bad code shape, blank name, missing allowsDecimal.
        postJson(owner, "{\"code\":\"T-B\",\"name\":\"  \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[?(@.field == 'code')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'code')].message").value("Use 1 to 10 letters or digits."))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'allowsDecimal')].code").value("NOT_NULL"));
        postJson(owner, "{\"code\":\"ABCDEFGHIJK\",\"name\":\"Too long code\",\"allowsDecimal\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("code"));
        postJson(owner, "{\"code\":\"X1\",\"name\":\"Bad\\u0007name\",\"allowsDecimal\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("name"));

        // List: q over code or name (starting-with first), status filter, paging.
        // "tab" is in TAB / Tablet (starts with it) and in "Strip of tablets" (contains it): TAB first.
        call(get(URL + "?q=tab"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].code").value("TAB")).andExpect(jsonPath("$.items[1].code").value("STRIP"));
        call(get(URL + "?q=ml"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Millilitre"));
        call(get(URL + "?q=litre"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.totalItems").value(3));
        call(get(URL + "?size=500"), owner).andExpect(status().isBadRequest());

        // Update under If-Match: rename and allow decimals; unchanged save keeps the version and writes no audit.
        putJson(owner, tab, 0, "{\"code\":\"tab\",\"name\":\"Tablets\",\"allowsDecimal\":true,\"active\":true}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.name").value("Tablets")).andExpect(jsonPath("$.allowsDecimal").value(true))
                .andExpect(jsonPath("$.version").value(1));
        long auditBefore = count(owner, "select count(*) from audit_log where entity_type = 'UNIT'");
        putJson(owner, tab, 1, "{\"code\":\" TAB\",\"name\":\"Tablets \",\"allowsDecimal\":true,\"active\":true}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'UNIT'")).isEqualTo(auditBefore);

        // A stale version is refused; no If-Match is 428.
        putJson(owner, tab, 0, "{\"code\":\"TAB\",\"name\":\"Old\",\"allowsDecimal\":false,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + tab).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"TAB\",\"name\":\"Old\",\"allowsDecimal\":false,\"active\":true}"), owner)
                .andExpect(status().isPreconditionRequired());

        // Update into another unit's code or name is refused; active is required on update.
        putJson(owner, ml, 0, "{\"code\":\"tab\",\"name\":\"Millilitre\",\"allowsDecimal\":true,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_CODE_TAKEN"));
        putJson(owner, ml, 0, "{\"code\":\"ML\",\"name\":\"tablets\",\"allowsDecimal\":true,\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_NAME_TAKEN"));
        putJson(owner, ml, 0, "{\"code\":\"ML\",\"name\":\"Millilitre\",\"allowsDecimal\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("active"));

        // Make inactive (never deleted) and filter by status.
        putJson(owner, ml, 0, "{\"code\":\"ML\",\"name\":\"Millilitre\",\"allowsDecimal\":true,\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].code").value("ML"));
        call(get(URL + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(put(URL + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"ZZ\",\"name\":\"Nope\",\"allowsDecimal\":false,\"active\":true}"), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_NOT_FOUND"));

        // Audit: 3 creates + 2 real updates, with only the changed values on update.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'UNIT'")).isEqualTo(5);
        String before = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select before::text from audit_log where entity_type = 'UNIT' and action = 'UPDATE' and entity_id = ?",
                String.class, tab.toString()));
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'UNIT' and action = 'UPDATE' and entity_id = ?",
                String.class, tab.toString()));
        assertThat(before).contains("\"name\": \"Tablet\"").contains("\"allowsDecimal\": false").doesNotContain("code");
        assertThat(after).contains("\"name\": \"Tablets\"").contains("\"allowsDecimal\": true").doesNotContain("active");

        // The database holds the shape: upper-case code only, no blank name, one code per tenant.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update unit set code = 'tab' where id = ?", tab))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update unit set name = '   ' where id = ?", tab))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update unit set code = 'ML' where id = ?", tab))).isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "unitsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "unitsb", "items-terms");
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, "{\"code\":\"BOX\",\"name\":\"Box\",\"allowsDecimal\":false}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Another tenant sees none of it, can't change it, and may use the same code and name for its own unit.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=box"), b).andExpect(jsonPath("$.totalItems").value(0));
        putJson(b, idA, 0, "{\"code\":\"BOX\",\"name\":\"Taken over\",\"allowsDecimal\":false,\"active\":true}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_UNIT_NOT_FOUND"));
        postJson(b, "{\"code\":\"box\",\"name\":\"Box\",\"allowsDecimal\":false}").andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Box"));

        // A billing operator (catalog.item.view only) can list but not add or change; an inventory manager can.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(post(URL).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"STRIP\",\"name\":\"Strip\",\"allowsDecimal\":false}")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(put(URL + "/" + idA).header("Authorization", billing).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"BOX\",\"name\":\"Boxes\",\"allowsDecimal\":false,\"active\":true}"))
                .andExpect(status().isForbidden());
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(post(URL).header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"STRIP\",\"name\":\"Strip\",\"allowsDecimal\":false}")).andExpect(status().isCreated());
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
