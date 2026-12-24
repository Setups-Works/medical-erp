package com.setupsworks.marunthagam.modules.inventory;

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
 * Batch category master (/masters/batch-categories, IJX-03) on PostgreSQL 17: starts empty, code stored upper-case and
 * unique per business, name unique ignoring case and spaces, field errors all at once, Idempotency-Key replays, If-Match
 * updates, unchanged saves writing nothing, deactivate and reactivate, the list filters and counts, audit, database
 * constraints, permissions and cross-tenant isolation. Synthetic data.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class BatchCategoryIntegrationTest {

    private static final String URL = "/api/v1/batch-categories";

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
    void batchCategoryRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bcowner", "items-terms");

        // Starts empty: nothing is seeded.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.counts.activeCount").value(0))
                .andExpect(jsonPath("$.counts.inactiveCount").value(0));

        // Create: code trimmed and upper-cased, text tidied, active, version 0.
        String res = postJson(owner, category(" cold-chain ", "  Cold   chain ", "Keep  at 2 to 8 C"), null)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.code").value("COLD-CHAIN")).andExpect(jsonPath("$.name").value("Cold chain"))
                .andExpect(jsonPath("$.description").value("Keep at 2 to 8 C"))
                .andExpect(jsonPath("$.active").value(true)).andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        UUID cold = UUID.fromString(JsonPath.read(res, "$.id"));
        postJson(owner, category("HIGH_VALUE", "High value", null), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").doesNotExist());
        postJson(owner, category("B1", "Narcotics", "   "), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").doesNotExist()); // a blank description is none

        // GET one: ETag = version.
        call(get(URL + "/" + cold), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Cold chain"));
        call(get(URL + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NOT_FOUND"));

        // Unique code in any case; unique name ignoring case and spaces.
        postJson(owner, category("cold-chain", "Something else", null), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_CODE_TAKEN"));
        postJson(owner, category("CC2", "COLDCHAIN", null), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        postJson(owner, category("CC2", "cold CHAIN", null), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));

        // Field errors, all at once: bad code, blank name, long description.
        postJson(owner, "{\"code\":\"A B\",\"name\":\"  \",\"description\":\"" + "x".repeat(301) + "\"}", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[?(@.field == 'code')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'description')].code").value("SIZE"));
        postJson(owner, category("A".repeat(31), "Too long code", null), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("code"));
        postJson(owner, category("OK1", "x".repeat(101), null), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        postJson(owner, category("OK1", "Bad\\u0007name", null), null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        postJson(owner, category("A".repeat(30), "x".repeat(100), "y".repeat(300)), null)
                .andExpect(status().isCreated()); // the edges are fine

        // Idempotency-Key: a retry returns the first category (200, replayed); another category with the key is 422.
        String key = UUID.randomUUID().toString();
        String first = postJson(owner, category("IDEM1", "Idempotent", null), key).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        postJson(owner, category("idem1", "IDEMPOTENT", null), key).andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")));
        postJson(owner, category("OTHER", "Another one", null), key).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        assertThat(count(owner, "select count(*) from batch_category")).isEqualTo(5);
        call(post(URL).header("Idempotency-Key", "not-a-uuid").contentType(MediaType.APPLICATION_JSON)
                .content(category("Z9", "Zed", null)), owner).andExpect(status().isBadRequest());

        // List: q (code or name, starting-with first), status, paging, counts.
        call(get(URL + "?q=cold"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].code").value("COLD-CHAIN"))
                .andExpect(jsonPath("$.counts.activeCount").value(1));
        call(get(URL + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // literal %, not a wildcard
        call(get(URL + "?q=_"), owner).andExpect(jsonPath("$.totalItems").value(1)); // only HIGH_VALUE has an underscore
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());

        // Update under If-Match; the code is not in the body and stays; an unchanged save keeps the version.
        putJson(owner, cold, 0, update("Cold chain (2-8 C)", null, true)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.name").value("Cold chain (2-8 C)"))
                .andExpect(jsonPath("$.code").value("COLD-CHAIN")).andExpect(jsonPath("$.description").doesNotExist());
        long audits = count(owner, "select count(*) from audit_log where entity_type = 'BATCH_CATEGORY'");
        putJson(owner, cold, 1, update(" Cold   chain (2-8 C) ", "  ", true)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BATCH_CATEGORY'")).isEqualTo(audits);

        // Stale version 409, missing If-Match 428, unreadable If-Match 400, name clash 409, missing active 400.
        putJson(owner, cold, 0, update("Old", null, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + cold).contentType(MediaType.APPLICATION_JSON).content(update("Old", null, true)), owner)
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(put(URL + "/" + cold).header("If-Match", "bogus").contentType(MediaType.APPLICATION_JSON)
                .content(update("Old", null, true)), owner).andExpect(status().isBadRequest());
        putJson(owner, cold, 1, update("high  VALUE", null, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        putJson(owner, cold, 1, "{\"name\":\"Cold\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("active"));
        call(put(URL + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("Nope", null, true)), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NOT_FOUND"));

        // Deactivate (never deleted), filter by status with counts, then reactivate; an inactive one keeps its name.
        putJson(owner, cold, 1, update("Cold chain (2-8 C)", null, false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(2));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.counts.activeCount").value(4)).andExpect(jsonPath("$.counts.inactiveCount").value(1));
        call(get(URL + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(4));
        postJson(owner, category("CC3", "cold chain (2-8 c)", null), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NAME_TAKEN"));
        putJson(owner, cold, 2, update("Cold chain (2-8 C)", null, true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true)).andExpect(jsonPath("$.version").value(3));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Audit: 5 creates + 3 real updates, only the changed values on update.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BATCH_CATEGORY'")).isEqualTo(8);
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'BATCH_CATEGORY' and action = 'UPDATE' "
                        + "and entity_id = ? order by at limit 1", String.class, cold.toString()));
        assertThat(after).contains("Cold chain (2-8 C)").doesNotContain("code");

        // The database holds the shape: upper-case code, a tidy name, one code and one name per business.
        assertRefused(owner, "update batch_category set code = 'a-01' where id = ?", cold);
        assertRefused(owner, "update batch_category set code = '' where id = ?", cold);
        assertRefused(owner, "update batch_category set code = 'A B' where id = ?", cold);
        assertRefused(owner, "update batch_category set name = '   ' where id = ?", cold);
        assertRefused(owner, "update batch_category set name = 'Two  spaces' where id = ?", cold);
        assertRefused(owner, "update batch_category set description = ' padded ' where id = ?", cold);
        assertRefused(owner, "update batch_category set code = 'B1' where id = ?", cold);
        assertRefused(owner, "update batch_category set name = 'HIGHVALUE' where id = ?", cold);
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bcsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bcsb", "items-terms");
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, category("SHARED", "Shared", null), null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Tenant B sees none of it, can't read or change it, and may reuse the code and the name.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.counts.activeCount").value(0));
        call(get(URL + "?q=shared"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/" + idA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NOT_FOUND"));
        putJson(b, idA, 0, update("Taken over", null, true)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BATCH_CATEGORY_NOT_FOUND"));
        postJson(b, category("SHARED", "Shared", null), null).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Shared"));
        // The idempotency key is per business: the same key in B is not A's category.
        String key = UUID.randomUUID().toString();
        postJson(a, category("K1", "Keyed", null), key).andExpect(status().isCreated());
        postJson(b, category("K1", "Keyed", null), key).andExpect(status().isCreated());

        // inventory.batchcategory.view and .manage: OWNER and INVENTORY_MANAGER. Everyone else has neither.
        String manager = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(get(URL).header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2));
        mvc.perform(post(URL).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                .content(category("NEW1", "New", null))).andExpect(status().isCreated());
        mvc.perform(put(URL + "/" + idA).header("Authorization", manager).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(update("Edited by manager", null, true)))
                .andExpect(status().isOk());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(category("NO1", "No", null)))
                .andExpect(status().isUnauthorized());
        for (String role : new String[] { "PHARMACIST", "BRANCH_MANAGER", "BILLING_OPERATOR" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/" + idA).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(category("NEW2", "New two", null))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(put(URL + "/" + idA).header("Authorization", bearer).header("If-Match", "\"1\"")
                    .contentType(MediaType.APPLICATION_JSON).content(update("Edited", null, true)))
                    .andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private static String category(String code, String name, String description) {
        return "{\"code\":\"%s\",\"name\":\"%s\"%s}".formatted(code, name,
                description == null ? "" : ",\"description\":\"" + description + "\"");
    }

    private static String update(String name, String description, boolean active) {
        return "{\"name\":\"%s\",\"active\":%s%s}".formatted(name, active,
                description == null ? "" : ",\"description\":\"" + description + "\"");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json, String idempotencyKey) throws Exception {
        MockHttpServletRequestBuilder req = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (idempotencyKey != null) {
            req.header("Idempotency-Key", idempotencyKey);
        }
        return call(req, who);
    }

    private ResultActions putJson(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void assertRefused(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(Exception.class);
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
