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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Brand master (/masters/brands, CAT-16) on PostgreSQL 17: brand names unique ignoring case and spacing, manufacturer and
 * marketer from the tenant's own manufacturer master, the medicine count, deactivate-not-delete, audit, permissions and
 * cross-tenant isolation (including the database's composite foreign keys). Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class BrandIntegrationTest {

    private static final String BRANDS = "/api/v1/brands";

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
    void brandRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "brandowner", "items-terms");
        UUID maker = manufacturer(owner, "Alpha Remedies Ltd", true);
        UUID seller = manufacturer(owner, "Beta Marketing", true);
        UUID retired = manufacturer(owner, "Old Pharma", false);

        call(get(BRANDS + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.manufacturers.length()").value(2))
                .andExpect(jsonPath("$.manufacturers[0].name").value("Alpha Remedies Ltd"));

        String res = postJson(owner, "{\"name\":\"  Dolo   650 \",\"manufacturerId\":\"%s\",\"marketerId\":\"%s\"}"
                .formatted(maker, seller)).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Dolo 650")).andExpect(jsonPath("$.manufacturerName").value("Alpha Remedies Ltd"))
                .andExpect(jsonPath("$.marketerName").value("Beta Marketing")).andExpect(jsonPath("$.itemCount").value(0))
                .andExpect(jsonPath("$.active").value(true)).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));
        UUID plain = UUID.fromString(JsonPath.read(postJson(owner, "{\"name\":\"Crocin\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.manufacturerId").doesNotExist()).andReturn().getResponse().getContentAsString(), "$.id"));

        // The same brand in any case or spacing is refused; blank is a field error; a clash on rename is refused.
        postJson(owner, "{\"name\":\"DOLO 650\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_BRAND_NAME_TAKEN"));
        postJson(owner, "{\"name\":\"  \"}").andExpect(status().isBadRequest());
        putJson(owner, plain, 0, "{\"name\":\"dolo 650\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_BRAND_NAME_TAKEN"));

        // Companies must be active manufacturers of the tenant (an inactive one is refused when newly chosen).
        postJson(owner, "{\"name\":\"X\",\"manufacturerId\":\"%s\"}".formatted(retired)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_MANUFACTURER_INACTIVE"));
        postJson(owner, "{\"name\":\"X\",\"marketerId\":\"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_MANUFACTURER_NOT_FOUND"));

        // Medicines whose brand text matches the name are counted (case and spacing ignored).
        item(owner, "Dolo 650 Tablet", "dolo  650");
        item(owner, "Dolo 650 Strip", "DOLO 650");
        item(owner, "Other", "Crocin Advance");
        call(get(BRANDS + "?q=dolo"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemCount").value(2));

        // List: search, company filter (either side), status filter, paging.
        call(get(BRANDS), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Crocin"));
        call(get(BRANDS + "?companyId=" + seller), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Dolo 650"));
        call(get(BRANDS + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(BRANDS + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BRANDS + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Change under If-Match: rename, clear the marketer, deactivate. An unchanged save keeps the version.
        putJson(owner, id, 0, "{\"name\":\"Dolo 650 mg\",\"manufacturerId\":\"%s\",\"active\":false}".formatted(maker))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.name").value("Dolo 650 mg")).andExpect(jsonPath("$.marketerId").doesNotExist())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.itemCount").value(0));
        putJson(owner, id, 1, "{\"name\":\"Dolo 650 mg\",\"manufacturerId\":\"%s\",\"active\":false}".formatted(maker))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        putJson(owner, id, 0, "{\"name\":\"Z\",\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(put(BRANDS + "/" + id).header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Z\",\"active\":true}")).andExpect(status().isPreconditionRequired());
        call(get(BRANDS + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));

        // A brand keeps an inactive manufacturer it already has; choosing one anew is still refused.
        setActive(owner, maker, false);
        putJson(owner, id, 1, "{\"name\":\"Dolo 650 mg\",\"manufacturerId\":\"%s\",\"active\":true}".formatted(maker))
                .andExpect(status().isOk()).andExpect(jsonPath("$.manufacturerName").value("Alpha Remedies Ltd"));
        putJson(owner, plain, 0, "{\"name\":\"Crocin\",\"manufacturerId\":\"%s\",\"active\":true}".formatted(maker))
                .andExpect(status().isBadRequest());
        setActive(owner, maker, true);

        // Audit: one entry per real change, companies by name, only changed values on update.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BRAND'")).isEqualTo(4);
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'BRAND' and action = 'UPDATE' and entity_id = ?"
                        + " order by at limit 1", String.class, id.toString()));
        assertThat(after).contains("Dolo 650 mg").doesNotContain("manufacturer");

        // The database holds the same-tenant rule: another tenant's manufacturer is refused even by direct insert.
        SignedUp other = CrossTenantSupport.signUp(mvc, "brandother", "items-terms");
        UUID foreign = manufacturer(other, "Foreign Co", true);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into brand (id, tenant_id, name, manufacturer_id, created_at, updated_at)
                values (?, ?, 'Smuggled', ?, now(), now())""", Uuids.v7(), owner.tenantId(), foreign)))
                .isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "brandsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "brandsb", "items-terms");
        UUID makerA = manufacturer(a, "Only A Pharma", true);
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, "{\"name\":\"Only A\",\"manufacturerId\":\"%s\"}".formatted(makerA))
                .andReturn().getResponse().getContentAsString(), "$.id"));

        // Another tenant sees none of it, can't change it, can't use its manufacturer, and may reuse the name.
        call(get(BRANDS), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BRANDS + "/options"), b).andExpect(jsonPath("$.manufacturers.length()").value(0));
        putJson(b, idA, 0, "{\"name\":\"Taken over\",\"active\":true}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BRAND_NOT_FOUND"));
        postJson(b, "{\"name\":\"B brand\",\"manufacturerId\":\"%s\"}".formatted(makerA)).andExpect(status().isNotFound());
        postJson(b, "{\"name\":\"Only A\"}").andExpect(status().isCreated());

        // A billing operator (item.view only) can't read or change brands; an inventory manager can.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(BRANDS).header("Authorization", billing)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(BRANDS).header("Authorization", billing).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\"}")).andExpect(status().isForbidden());
        mvc.perform(get(BRANDS + "/options").header("Authorization", billing)).andExpect(status().isForbidden());
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(post(BRANDS).header("Authorization", inventory).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Crocin\"}")).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, SignedUp who)
            throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(BRANDS).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(BRANDS + "/" + id).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private UUID manufacturer(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, active));
        return id;
    }

    /** Under the tenant's own RLS context, like the app; a bare jdbc call would update nothing. */
    private void setActive(SignedUp who, UUID manufacturerId, boolean active) {
        Integer n = TenantContext.callAs(who.tenantId(), who.userId(),
                () -> jdbc.update("update manufacturer set is_active = ? where id = ?", active, manufacturerId));
        assertThat(n).isEqualTo(1);
    }

    private void item(SignedUp who, String name, String brand) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, brand, created_at, updated_at) values (?, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), name, brand, now, now));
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
