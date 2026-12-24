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
 * Medicine categories page (/masters/categories, CAT-06) on PostgreSQL 17: categories and therapeutic classes as
 * two-level trees, storage conditions, names unique ignoring case, deactivate-not-delete rules, audit entries,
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
class CategoryIntegrationTest {

    private static final String CATEGORIES = "/api/v1/item-categories";
    private static final String STORAGE = "/api/v1/storage-conditions";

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
    void categoryTreeRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "catowner", "items-terms");

        String tablets = create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"  Tablets \"}").andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.name").value("Tablets"))
                .andExpect(jsonPath("$.parentId").doesNotExist()).andReturn().getResponse().getContentAsString();
        UUID tabletsId = UUID.fromString(JsonPath.read(tablets, "$.id"));
        String coated = create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"Coated\",\"parentId\":\"%s\"}".formatted(tabletsId))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.parentName").value("Tablets")).andReturn()
                .getResponse().getContentAsString();
        UUID coatedId = UUID.fromString(JsonPath.read(coated, "$.id"));

        // The same name again (any case) is refused, at the top and under the same parent; another parent is fine.
        create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"TABLETS\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_NAME_TAKEN"));
        create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"coated\",\"parentId\":\"%s\"}".formatted(tabletsId))
                .andExpect(status().isConflict());
        create(owner, "{\"kind\":\"THERAPEUTIC_CLASS\",\"name\":\"Tablets\"}").andExpect(status().isCreated());

        // Only two levels, same kind, never the wrong tenant's or an unknown parent.
        create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"Deep\",\"parentId\":\"%s\"}".formatted(coatedId))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_PARENT_INVALID"));
        create(owner, "{\"kind\":\"THERAPEUTIC_CLASS\",\"name\":\"Mixed\",\"parentId\":\"%s\"}".formatted(tabletsId))
                .andExpect(status().isBadRequest());
        create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"Lost\",\"parentId\":\"%s\"}".formatted(UUID.randomUUID()))
                .andExpect(status().isNotFound());
        create(owner, "{\"kind\":\"OTHER\",\"name\":\"X\"}").andExpect(status().isBadRequest());
        create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"  \"}").andExpect(status().isBadRequest());

        // The database holds the two-level rule too (a child of a child is refused even by a direct insert).
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item_category (id, tenant_id, kind, parent_id, name, created_at, updated_at)
                values (?, ?, 'CATEGORY', ?, 'Deep', now(), now())""", Uuids.v7(), owner.tenantId(), coatedId)))
                .isInstanceOf(Exception.class);

        // List: top level first, its sub-groups after it; filtered by kind.
        call(get(CATEGORIES + "?kind=CATEGORY"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].name").value("Tablets"))
                .andExpect(jsonPath("$[1].name").value("Coated"));
        call(get(CATEGORIES + "?kind=BAD"), owner).andExpect(status().isBadRequest());

        // A parent with an active sub-group can't be made inactive; after the sub-group is, it can. A sub-group of
        // an inactive parent can't be made active.
        save(owner, tabletsId, 0, "{\"name\":\"Tablets\",\"active\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_HAS_ACTIVE_CHILDREN"));
        save(owner, coatedId, 0, "{\"name\":\"Coated tabs\",\"active\":false}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.active").value(false));
        save(owner, tabletsId, 0, "{\"name\":\"Tablets\",\"active\":false}").andExpect(status().isOk());
        save(owner, coatedId, 1, "{\"name\":\"Coated tabs\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_PARENT_INACTIVE"));
        create(owner, "{\"kind\":\"CATEGORY\",\"name\":\"New\",\"parentId\":\"%s\"}".formatted(tabletsId))
                .andExpect(status().isBadRequest());

        // Stale version, unchanged save (no new version, no audit entry), missing If-Match.
        save(owner, tabletsId, 0, "{\"name\":\"Tablets\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        save(owner, tabletsId, 1, "{\"name\":\"Tablets\",\"active\":false}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        mvc.perform(put(CATEGORIES + "/" + tabletsId).header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"T\",\"active\":true}"))
                .andExpect(status().isPreconditionRequired());
        call(get(CATEGORIES + "?active=false"), owner).andExpect(jsonPath("$.length()").value(2));

        // Audit: one entry per real change, with only the changed values.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM_CATEGORY'")).isEqualTo(5);
        Object after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'ITEM_CATEGORY' and entity_id = ? and action = 'UPDATE'"
                        + " order by at limit 1", String.class, coatedId.toString()));
        assertThat((String) after).contains("Coated tabs").doesNotContain("kind");
    }

    @Test
    void storageConditions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "storowner", "items-terms");

        String body = "{\"name\":\"Cold chain\",\"minTempC\":2,\"maxTempC\":8.0,\"coldChain\":true}";
        String res = call(post(STORAGE).contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.coldChain").value(true))
                .andExpect(jsonPath("$.minTempC").value(2)).andExpect(jsonPath("$.active").value(true)).andReturn()
                .getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));
        call(post(STORAGE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"below 25\",\"maxTempC\":25,\"coldChain\":false}"), owner)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.minTempC").doesNotExist());

        call(post(STORAGE).contentType(MediaType.APPLICATION_JSON).content(body.replace("Cold chain", "COLD CHAIN")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_STORAGE_NAME_TAKEN"));
        call(post(STORAGE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Odd\",\"minTempC\":9,\"maxTempC\":3,\"coldChain\":false}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CATALOG_STORAGE_RANGE_INVALID"));
        call(post(STORAGE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Hot\",\"maxTempC\":150,\"coldChain\":false}"), owner)
                .andExpect(status().isBadRequest());
        call(post(STORAGE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Fine\",\"maxTempC\":2.55,\"coldChain\":false}"), owner)
                .andExpect(status().isBadRequest());

        // Whole-value update under If-Match; unchanged save keeps the version; deactivate instead of delete.
        call(put(STORAGE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Cold chain\",\"minTempC\":2,\"maxTempC\":8,\"coldChain\":true}"), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""));
        call(put(STORAGE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Cold chain 2-8\",\"minTempC\":2,\"maxTempC\":8,\"coldChain\":true,\"active\":false}"),
                owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.active").value(false));
        call(put(STORAGE + "/" + id).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Cold chain\",\"coldChain\":true}"), owner).andExpect(status().isConflict());
        call(get(STORAGE + "?active=true"), owner).andExpect(jsonPath("$.length()").value(1));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'STORAGE_CONDITION'")).isEqualTo(3);
    }

    @Test
    void categoryDiscountCapsAreValidatedAndVersioned() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "catdisc", "items-terms");
        String created = create(owner,
                "{\"kind\":\"CATEGORY\",\"name\":\"Discounted\",\"maxDiscountPct\":\"12.5\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.maxDiscountPct").value("12.50"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(created, "$.id"));

        save(owner, id, 0,
                "{\"name\":\"Discounted\",\"active\":true,\"maxDiscountPct\":\"10\"}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.maxDiscountPct").value("10.00"));
        save(owner, id, 1,
                "{\"name\":\"Discounted\",\"active\":true,\"maxDiscountPct\":\"101\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_DISCOUNT_INVALID"));
        create(owner,
                "{\"kind\":\"THERAPEUTIC_CLASS\",\"name\":\"No cap\",\"maxDiscountPct\":\"5\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_DISCOUNT_NOT_ALLOWED"));
        save(owner, id, 1,
                "{\"name\":\"Discounted\",\"active\":true,\"maxDiscountPct\":\"\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxDiscountPct").doesNotExist());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "catsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "catsb", "items-terms");
        String made = create(a, "{\"kind\":\"CATEGORY\",\"name\":\"Only A\"}").andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(made, "$.id"));
        String cond = call(post(STORAGE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Only A\",\"coldChain\":false}"), a).andReturn().getResponse().getContentAsString();
        UUID condId = UUID.fromString(JsonPath.read(cond, "$.id"));

        // Another tenant sees none of it, can't change it, and may reuse the same names for its own.
        call(get(CATEGORIES), b).andExpect(jsonPath("$.length()").value(0));
        call(get(STORAGE), b).andExpect(jsonPath("$.length()").value(0));
        save(b, id, 0, "{\"name\":\"Taken over\",\"active\":true}").andExpect(status().isNotFound());
        call(put(STORAGE + "/" + condId).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Taken\",\"coldChain\":false}"), b).andExpect(status().isNotFound());
        create(b, "{\"kind\":\"CATEGORY\",\"name\":\"only a\",\"parentId\":\"%s\"}".formatted(id))
                .andExpect(status().isNotFound());
        create(b, "{\"kind\":\"CATEGORY\",\"name\":\"Only A\"}").andExpect(status().isCreated());

        // A billing operator (item.view only) can't read or change any of it.
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(a.tenantId(), a.userId(), () -> users.save(new AppUser(a.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff Billing", Set.of("BILLING_OPERATOR"), Instant.now())));
        String login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String billing = "Bearer " + JsonPath.read(login, "$.accessToken");
        mvc.perform(get(CATEGORIES).header("Authorization", billing)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(CATEGORIES).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"CATEGORY\",\"name\":\"X\"}")).andExpect(status().isForbidden());
        mvc.perform(get(STORAGE).header("Authorization", billing)).andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions create(SignedUp who, String json) throws Exception {
        return call(post(CATEGORIES).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions save(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(CATEGORIES + "/" + id).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }
}
