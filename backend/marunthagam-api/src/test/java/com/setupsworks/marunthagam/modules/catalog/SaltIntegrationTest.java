package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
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
 * Generic / salt master (/masters/salts, CAT-15) on PostgreSQL 17: salt names unique ignoring case and spacing,
 * compositions stored once whatever the line order or trailing zeros, the unit list, deactivate-not-delete rules, audit,
 * permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SaltIntegrationTest {

    private static final String SALTS = "/api/v1/salts";
    private static final String COMPOSITIONS = "/api/v1/compositions";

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
    void saltNamesAndList() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "saltowner", "items-terms");

        call(get(SALTS + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.units[0].code").value("MG")).andExpect(jsonPath("$.units.length()").value(7));

        UUID para = salt(owner, "  Paracetamol ");
        call(get(SALTS), owner).andExpect(jsonPath("$.items[0].name").value("Paracetamol"));
        // Same salt in any case or spacing is refused; another name is fine.
        postJson(owner, SALTS, "{\"name\":\"PARACETAMOL\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_SALT_NAME_TAKEN"));
        postJson(owner, SALTS, "{\"name\":\"Para  cetamol\"}").andExpect(status().isCreated());
        postJson(owner, SALTS, "{\"name\":\"  \"}").andExpect(status().isBadRequest());
        salt(owner, "Caffeine");
        salt(owner, "Ibuprofen");

        // Search: names containing it, starting-with first; the % sign is literal; paged envelope.
        call(get(SALTS + "?q=ca"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Caffeine"));
        call(get(SALTS + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(SALTS + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(SALTS + "?size=0"), owner).andExpect(status().isBadRequest());

        // Rename under If-Match; unchanged save keeps the version; a clash with another salt is refused.
        putJson(owner, SALTS + "/" + para, 0, "{\"name\":\"Paracetamol IP\",\"active\":true}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        putJson(owner, SALTS + "/" + para, 1, "{\"name\":\"Paracetamol IP\",\"active\":true}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        putJson(owner, SALTS + "/" + para, 0, "{\"name\":\"X\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(owner, SALTS + "/" + para, 1, "{\"name\":\"caffeine\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_SALT_NAME_TAKEN"));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'SALT'")).isEqualTo(5);
    }

    @Test
    void compositionIsStoredOnce() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "compowner", "items-terms");
        UUID para = salt(owner, "Paracetamol");
        UUID caf = salt(owner, "Caffeine");

        String one = "{\"lines\":[{\"saltId\":\"%s\",\"strength\":650,\"unit\":\"mg\"},{\"saltId\":\"%s\",\"strength\":50,\"unit\":\"MG\"}]}"
                .formatted(para, caf);
        String res = postJson(owner, COMPOSITIONS, one).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Caffeine 50 mg + Paracetamol 650 mg"))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));

        // The same salts, strengths and units are refused: other order, trailing zeros, lower-case unit.
        String again = "{\"lines\":[{\"saltId\":\"%s\",\"strength\":50.000,\"unit\":\"mg\"},{\"saltId\":\"%s\",\"strength\":650.0,\"unit\":\"mg\"}]}"
                .formatted(caf, para);
        postJson(owner, COMPOSITIONS, again).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_COMPOSITION_EXISTS"));
        // A different strength, or a subset, is a different composition.
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":500,\"unit\":\"MG\"}]}".formatted(para))
                .andExpect(status().isCreated());
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":650,\"unit\":\"MG\"}]}".formatted(para))
                .andExpect(status().isCreated());
        assertThat(count(owner, "select count(*) from composition")).isEqualTo(3);

        // Bad input.
        postJson(owner, COMPOSITIONS, "{\"lines\":[]}").andExpect(status().isBadRequest());
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":0,\"unit\":\"MG\"}]}".formatted(para))
                .andExpect(status().isBadRequest());
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":1.2345,\"unit\":\"MG\"}]}".formatted(para))
                .andExpect(status().isBadRequest());
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":5,\"unit\":\"STONE\"}]}".formatted(para))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_COMPOSITION_UNIT_UNKNOWN"));
        postJson(owner, COMPOSITIONS, ("{\"lines\":[{\"saltId\":\"%s\",\"strength\":5,\"unit\":\"MG\"},"
                + "{\"saltId\":\"%s\",\"strength\":6,\"unit\":\"MG\"}]}").formatted(para, para))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_COMPOSITION_DUPLICATE_SALT"));
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":5,\"unit\":\"MG\"}]}".formatted(UUID.randomUUID()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_SALT_NOT_FOUND"));

        // A salt in an active composition can't be made inactive; once the compositions are inactive, it can. An
        // inactive salt can't join a new composition, and its compositions can't be made active again.
        UUID para0 = UUID.fromString(JsonPath.read(call(get(SALTS + "?q=paracetamol"), owner).andReturn().getResponse()
                .getContentAsString(), "$.items[0].id"));
        assertThat(para0).isEqualTo(para);
        putJson(owner, SALTS + "/" + para, 0, "{\"name\":\"Paracetamol\",\"active\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_SALT_IN_ACTIVE_COMPOSITION"));
        for (Object cid : JsonPath.<java.util.List<Object>>read(call(get(COMPOSITIONS), owner).andReturn().getResponse()
                .getContentAsString(), "$.items[*].id")) {
            putJson(owner, COMPOSITIONS + "/" + cid, 0, "{\"active\":false}").andExpect(status().isOk())
                    .andExpect(header().string("ETag", "\"1\""));
        }
        putJson(owner, COMPOSITIONS + "/" + id, 1, "{\"active\":false}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        putJson(owner, SALTS + "/" + para, 0, "{\"name\":\"Paracetamol\",\"active\":false}").andExpect(status().isOk());
        postJson(owner, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":1,\"unit\":\"G\"}]}".formatted(para))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_SALT_INACTIVE"));
        putJson(owner, COMPOSITIONS + "/" + id, 1, "{\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_COMPOSITION_SALT_INACTIVE"));
        putJson(owner, COMPOSITIONS + "/" + id, 0, "{\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        // Search by salt name, filter by status.
        call(get(COMPOSITIONS + "?q=caff"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(COMPOSITIONS + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(0));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COMPOSITION'")).isEqualTo(6);

        // The database refuses a repeated key and a line with an unknown unit even by direct insert.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update composition_line set unit_code = 'STONE' where composition_id = ?", id)))
                .isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "saltsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "saltsb", "items-terms");
        UUID paraA = salt(a, "Paracetamol");
        String comp = postJson(a, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":650,\"unit\":\"MG\"}]}".formatted(paraA))
                .andReturn().getResponse().getContentAsString();
        UUID compA = UUID.fromString(JsonPath.read(comp, "$.id"));

        // Another tenant sees none of it, can't change it or build a composition from its salt, may reuse the name.
        call(get(SALTS), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(COMPOSITIONS), b).andExpect(jsonPath("$.totalItems").value(0));
        putJson(b, SALTS + "/" + paraA, 0, "{\"name\":\"Taken\",\"active\":true}").andExpect(status().isNotFound());
        putJson(b, COMPOSITIONS + "/" + compA, 0, "{\"active\":false}").andExpect(status().isNotFound());
        postJson(b, COMPOSITIONS, "{\"lines\":[{\"saltId\":\"%s\",\"strength\":650,\"unit\":\"MG\"}]}".formatted(paraA))
                .andExpect(status().isNotFound());
        salt(b, "Paracetamol");

        // A billing operator (catalog.item.view) can read but not change; an inventory manager can change.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(SALTS).header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(COMPOSITIONS).header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(get(SALTS + "/options").header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(post(SALTS).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\"}")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(COMPOSITIONS).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"lines\":[{\"saltId\":\"%s\",\"strength\":1,\"unit\":\"MG\"}]}".formatted(paraA)))
                .andExpect(status().isForbidden());
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(post(SALTS).header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ibuprofen\"}")).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String url, String json) throws Exception {
        return call(post(url)
                .contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, String url, long version, String json) throws Exception {
        return call(put(url)
                .header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private UUID salt(SignedUp who, String name) throws Exception {
        String res = postJson(who, SALTS, "{\"name\":\"%s\"}".formatted(name)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
