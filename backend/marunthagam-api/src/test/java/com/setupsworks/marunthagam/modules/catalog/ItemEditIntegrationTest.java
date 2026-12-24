package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;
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
 * Edit medicine (/masters/items/[id]/edit, CAT-01) on PostgreSQL 17: read with ETag, change under If-Match,
 * validation, unique code, manufacturer by name, the audit entry, permissions and cross-tenant isolation. Items are
 * inserted directly (the Add medicine page is separate). Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ItemEditIntegrationTest {

    private static final String URL = "/api/v1/items/";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper json;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void readChangeAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "itemedit", "items-terms");
        UUID alpha = manufacturer(owner, "Alpha Remedies Ltd");
        UUID id = item(owner, "PARA650", "Paracip 650 Tablet", alpha);

        call(get(URL + id), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Paracip 650 Tablet"))
                .andExpect(jsonPath("$.manufacturerName").value("Alpha Remedies Ltd"))
                .andExpect(jsonPath("$.packQuantity").value("15"))
                .andExpect(jsonPath("$.schedule").doesNotExist())
                .andExpect(jsonPath("$.source").value("MANUAL"))
                .andExpect(jsonPath("$.version").value(0));

        // Change: schedule confirmed, new pack, manufacturer retyped in another case (same maker, no new row).
        Map<String, Object> body = body("Paracip 650 Tablet");
        body.put("code", "PARA650");
        body.put("manufacturerName", "ALPHA remedies ltd");
        body.put("schedule", "h");
        body.put("rxRequired", true);
        body.put("packQuantity", "10.5");
        body.put("hsnCode", "300490");
        save(owner, id, 0, body).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.schedule").value("H"))
                .andExpect(jsonPath("$.scheduleLabel").value("Schedule H"))
                .andExpect(jsonPath("$.rxRequired").value(true))
                .andExpect(jsonPath("$.packQuantity").value("10.5"))
                .andExpect(jsonPath("$.manufacturerId").value(alpha.toString()))
                .andExpect(jsonPath("$.manufacturerName").value("Alpha Remedies Ltd"))
                .andExpect(jsonPath("$.code").value("PARA650"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(count(owner, "select count(*) from manufacturer")).isEqualTo(1);

        // One audit entry with only the changed values.
        Map<String, Object> entry = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForMap("""
                select action, summary, before::text as before, after::text as after from audit_log
                 where entity_type = 'ITEM' and entity_id = ?""", id.toString()));
        assertThat(entry.get("action")).isEqualTo("UPDATE");
        assertThat(entry.get("summary")).isEqualTo("Changed medicine Paracip 650 Tablet");
        assertThat((String) entry.get("after")).contains("\"schedule\": \"H\"").doesNotContain("\"name\"");
        assertThat((String) entry.get("before")).contains("\"packQuantity\": \"15\"");

        // Saving the same values again: no new version, no new audit entry.
        save(owner, id, 1, body).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM'")).isEqualTo(1);

        // A new manufacturer name adds the maker (audited); blank text clears; deactivate instead of delete.
        body.put("manufacturerName", "  Beta Labs Pvt Ltd ");
        body.put("code", "");
        body.put("hsnCode", " ");
        body.put("active", false);
        save(owner, id, 1, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.manufacturerName").value("Beta Labs Pvt Ltd"))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.hsnCode").doesNotExist())
                .andExpect(jsonPath("$.active").value(false));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'MANUFACTURER'")).isEqualTo(1);

        // Form lists: every active manufacturer (not only those in use).
        call(get(URL + "form-options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.manufacturers.length()").value(2))
                .andExpect(jsonPath("$.schedules[0].code").value("OTC"));
    }

    @Test
    void savingAddsTheMissingMastersAndKeepsAPackUnitOnceSet() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "itemmasters", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "itemmastersb", "items-terms");
        UUID id = item(owner, "ACC1", "Accel Plus Tablet", null);

        Map<String, Object> body = body("Accel Plus Tablet");
        body.put("brand", "Accel Plus");
        body.put("manufacturerName", "Demo Labs Ltd");
        body.put("marketedBy", "Demo Marketing");
        body.put("composition", "Aceclofenac (100mg) + Paracetamol (325mg)");
        body.put("referenceId", "DDID0001");
        body.put("classification", Map.of("categoryName", "Pain relief", "therapeuticClassName", "Pain relief",
                "packUnitName", "Refill pouch"));
        save(owner, id, 0, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.category.name").value("Pain relief"))
                .andExpect(jsonPath("$.therapeuticClass.name").value("Pain relief"))
                .andExpect(jsonPath("$.packUnit.code").value("REFILLPOUC"))
                .andExpect(jsonPath("$.source").value("MANUAL"));
        assertThat(count(owner, "select count(*) from brand b join manufacturer m on m.id = b.manufacturer_id "
                + "join manufacturer k on k.id = b.marketer_id where b.name = 'Accel Plus'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from salt where name in ('Aceclofenac', 'Paracetamol')")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from composition")).isEqualTo(1);
        assertThat(count(other, "select count(*) from item_category where name = 'Pain relief'")).isZero();

        // The same names again change nothing; without the block the three stay as they are.
        save(owner, id, 1, body).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        body.remove("classification");
        body.put("printName", "Accel Plus");
        save(owner, id, 1, body).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.category.name").value("Pain relief"));

        // Stock counts in the pack unit: another one is refused and leaves no new unit behind.
        body.put("classification", Map.of("categoryName", "Pain relief", "packUnitName", "Other pouch"));
        save(owner, id, 2, body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_UNIT_FIXED"));
        assertThat(count(owner, "select count(*) from unit where name = 'Other pouch'")).isZero();

        // Another business's category can't be used.
        UUID foreign = Uuids.v7();
        TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.update("""
                insert into item_category (id, tenant_id, kind, name, created_at, updated_at)
                values (?, ?, 'CATEGORY', 'Theirs', now(), now())""", foreign, other.tenantId()));
        body.put("classification", Map.of("categoryId", foreign.toString(), "packUnitName", "Refill pouch"));
        save(owner, id, 2, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_CATEGORY_NOT_FOUND"));
    }

    @Test
    void refusesStaleAndInvalidChanges() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "itemrules", "items-terms");
        UUID id = item(owner, "ONE", "First Tablet", null);
        item(owner, "TWO", "Second Tablet", null);

        // If-Match is required and must be the current version.
        call(put(URL + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body("First Tablet"))), owner)
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        save(owner, id, 7, body("First Tablet")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        // Codes stay unique per tenant, ignoring case.
        Map<String, Object> dup = body("First Tablet");
        dup.put("code", "two");
        save(owner, id, 0, dup).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_CODE_TAKEN"));

        Map<String, Object> schedule = body("First Tablet");
        schedule.put("schedule", "Q");
        save(owner, id, 0, schedule).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SCHEDULE_UNKNOWN"));

        Map<String, Object> zero = body("First Tablet");
        zero.put("packQuantity", "0");
        save(owner, id, 0, zero).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_PACK_QUANTITY_INVALID"));

        // Field errors from Bean Validation.
        Map<String, Object> bad = body("  ");
        bad.put("hsnCode", "12345");
        bad.put("packQuantity", "1.2345");
        bad.put("code", "A B");
        save(owner, id, 0, bad).andExpect(status().isBadRequest());
        for (Map.Entry<String, Object> e : Map.<String, Object>of("hsnCode", "12345", "packQuantity", "1.2345",
                "code", "A B", "brand", "x".repeat(121)).entrySet()) {
            Map<String, Object> one = body("First Tablet");
            one.put(e.getKey(), e.getValue());
            save(owner, id, 0, one).andExpect(status().isBadRequest());
        }

        call(get(URL + Uuids.v7()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        // Nothing was written by the refused calls.
        call(get(URL + id), owner).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void permissionAndAnotherTenantsItem() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "itemedita", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "itemeditb", "items-terms");
        UUID id = item(a, "AONLY", "Tenant A Tablet", null);

        // Another tenant can neither read nor change it (404, as if it didn't exist).
        call(get(URL + id), b).andExpect(status().isNotFound());
        save(b, id, 0, body("Taken over")).andExpect(status().isNotFound());
        call(get(URL + id), a).andExpect(jsonPath("$.name").value("Tenant A Tablet"))
                .andExpect(jsonPath("$.version").value(0));

        // A billing operator may read a medicine but not change it or load the form lists.
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL + id).header("Authorization", billing)).andExpect(status().isOk());
        mvc.perform(put(URL + id).header("Authorization", billing).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body("X"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL + "form-options").header("Authorization", billing)).andExpect(status().isForbidden());

        // An inventory manager may change it.
        String inventory = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(put(URL + id).header("Authorization", inventory).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body("Tenant A Tablet 2"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Tenant A Tablet 2"));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions save(SignedUp who, UUID id, long version, Map<String, Object> body) throws Exception {
        return call(put(URL + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), who);
    }

    /** The values item() inserts, so a save with only the changes under test changes nothing else. */
    private static Map<String, Object> body(String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", null);
        m.put("name", name);
        m.put("dosageForm", "Tablet");
        m.put("packType", "Strip");
        m.put("packQuantity", "15");
        m.put("packLabel", "strip of 15 tablets");
        m.put("active", true);
        return m;
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private UUID manufacturer(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, owner.tenantId(), name));
        return id;
    }

    private UUID item(SignedUp owner, String code, String name, UUID manufacturerId) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, manufacturer_id, dosage_form, pack_type, pack_quantity,
                                  pack_label, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'Tablet', 'Strip', 15.000, 'strip of 15 tablets', ?, ?)""",
                id, owner.tenantId(), code, name, manufacturerId, now, now));
        return id;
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
