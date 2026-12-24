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
import java.util.LinkedHashMap;
import java.util.List;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Item merge (POST /api/v1/items/merge, CAT-11) on PostgreSQL 17: the happy path with audit, every refusal, stale
 * versions, a merged medicine that stays readable but can't change, cross-tenant isolation, permissions and the
 * database constraints. Items are inserted directly. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ItemMergeIntegrationTest {

    private static final String URL = "/api/v1/items/";
    private static final String MERGE = URL + "merge";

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
    void mergesKeepsHistoryAndAudits() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mergeok", "items-terms");
        UUID alpha = manufacturer(owner, "Alpha Remedies Ltd");
        UUID keep = item(owner, "KEEP", "Paracip 650 Tablet", alpha, "Tablet", "H");
        UUID dup = item(owner, "DUP", "Paracip 650 Tab", alpha, "tablet ", "H");

        merge(owner, keep, dup, 0, 0).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.mergedId").value(dup.toString()))
                .andExpect(jsonPath("$.item.id").value(keep.toString()))
                .andExpect(jsonPath("$.item.name").value("Paracip 650 Tablet"))
                .andExpect(jsonPath("$.item.active").value(true))
                .andExpect(jsonPath("$.item.version").value(1));

        // The duplicate is kept as history: inactive, unchanged, pointing at the survivor, still readable.
        call(get(URL + dup), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Paracip 650 Tab"))
                .andExpect(jsonPath("$.code").value("DUP"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.mergedIntoId").value(keep.toString()))
                .andExpect(jsonPath("$.mergedIntoName").value("Paracip 650 Tablet"))
                .andExpect(jsonPath("$.mergedAt").exists())
                .andExpect(jsonPath("$.version").value(1));
        call(get(URL + keep), owner).andExpect(jsonPath("$.mergedIntoId").doesNotExist());
        call(get(URL + dup + "/history"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("MERGE"));
        // Still in the "inactive" list, out of the default list.
        call(get("/api/v1/items?status=ACTIVE"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get("/api/v1/items?status=INACTIVE"), owner).andExpect(jsonPath("$.totalItems").value(1));

        // One MERGE audit entry on each medicine.
        Map<String, Object> merged = auditOf(owner, dup);
        assertThat(merged.get("action")).isEqualTo("MERGE");
        assertThat((String) merged.get("before")).contains("\"active\": true");
        assertThat((String) merged.get("after")).contains("\"active\": false").contains(keep.toString());
        Map<String, Object> survivor = auditOf(owner, keep);
        assertThat(survivor.get("action")).isEqualTo("MERGE");
        assertThat((String) survivor.get("after")).contains(dup.toString());

        // Final: nothing can be merged again, either way round.
        merge(owner, keep, dup, 1, 1).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGE_ALREADY_MERGED"));
        merge(owner, dup, keep, 1, 1).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGE_ALREADY_MERGED"));
    }

    @Test
    void refusesSameInactiveMismatchedAndStale() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mergerules", "items-terms");
        UUID alpha = manufacturer(owner, "Alpha Remedies Ltd");
        UUID beta = manufacturer(owner, "Beta Labs Pvt Ltd");
        UUID a = item(owner, "A", "Alpha One", alpha, "Tablet", "H");
        UUID b = item(owner, "B", "Alpha Two", alpha, "Tablet", "H");

        merge(owner, a, a, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGE_SAME"));

        // Stale version of either side.
        merge(owner, a, b, 5, 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        merge(owner, a, b, 0, 5).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        // Unknown id.
        merge(owner, a, Uuids.v7(), 0, 0).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));

        // Each field on its own, then all three: the message and errors[] name the differing fields.
        UUID otherMaker = item(owner, "M", "Other maker", beta, "Tablet", "H");
        merge(owner, a, otherMaker, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGE_MISMATCH"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("manufacturer")))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("manufacturer"));
        UUID otherForm = item(owner, "F", "Other form", alpha, "Syrup", "H");
        merge(owner, a, otherForm, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("dosageForm"));
        UUID otherSchedule = item(owner, "S", "Other schedule", alpha, "Tablet", null);
        merge(owner, a, otherSchedule, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("schedule"));
        UUID all = item(owner, "ALL", "All differ", beta, "Syrup", "X");
        merge(owner, a, all, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.length()").value(3));

        // Inactive on either side.
        UUID off = item(owner, "OFF", "Inactive one", alpha, "Tablet", "H");
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set is_active = false where id = ?", off));
        merge(owner, a, off, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGE_INACTIVE"));
        merge(owner, off, a, 0, 0).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGE_INACTIVE"));

        // Bean Validation: ids and versions are required, versions are not negative.
        call(post(MERGE).contentType(MediaType.APPLICATION_JSON).content("{}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(4));
        merge(owner, a, b, -1, 0).andExpect(status().isBadRequest());

        // Nothing was written by the refused calls.
        assertThat(count(owner, "select count(*) from item where merged_into_id is not null")).isZero();
        assertThat(count(owner, "select count(*) from audit_log where action = 'MERGE'")).isZero();
        call(get(URL + a), owner).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void mergedMedicineCannotBeEditedOrReactivated() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mergefrozen", "items-terms");
        UUID keep = item(owner, "K", "Keep Tablet", null, "Tablet", null);
        UUID dup = item(owner, "D", "Dup Tablet", null, "Tablet", null);
        merge(owner, keep, dup, 0, 0).andExpect(status().isOk());

        Map<String, Object> edit = new LinkedHashMap<>();
        edit.put("name", "Renamed");
        edit.put("active", false);
        call(put(URL + dup).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(edit)), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGED"));
        edit.put("name", "Dup Tablet");
        edit.put("active", true);
        call(put(URL + dup).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(edit)), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_MERGED"));
        call(get(URL + dup), owner).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.name").value("Dup Tablet"));

        // The survivor is still editable with its new version.
        Map<String, Object> keepEdit = new LinkedHashMap<>();
        keepEdit.put("name", "Keep Tablet 2");
        keepEdit.put("active", true);
        call(put(URL + keep).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(keepEdit)), owner).andExpect(status().isOk());
        // ... and the old version is stale.
        call(put(URL + keep).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(keepEdit)), owner).andExpect(status().isConflict());
    }

    @Test
    void anotherTenantsItemsAreNotFound() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "mergetenanta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "mergetenantb", "items-terms");
        UUID a1 = item(a, "A1", "A One", null, "Tablet", null);
        UUID a2 = item(a, "A2", "A Two", null, "Tablet", null);
        UUID b1 = item(b, "B1", "B One", null, "Tablet", null);
        UUID b2 = item(b, "B2", "B Two", null, "Tablet", null);

        // Tenant A's ids in tenant B's call: 404, and nothing changes for A.
        merge(b, a1, a2, 0, 0).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        // One of each (keep is B's own, merge is A's, and the other way round): also 404.
        merge(b, b1, a2, 0, 0).andExpect(status().isNotFound());
        merge(b, a1, b2, 0, 0).andExpect(status().isNotFound());
        assertThat(count(a, "select count(*) from item where merged_into_id is not null")).isZero();
        call(get(URL + a1), a).andExpect(jsonPath("$.version").value(0));

        // Each tenant merges its own.
        merge(a, a1, a2, 0, 0).andExpect(status().isOk());
        merge(b, b1, b2, 0, 0).andExpect(status().isOk());
        // A merged item of A is invisible to B.
        call(get(URL + a2), b).andExpect(status().isNotFound());
    }

    @Test
    void permissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mergeperm", "items-terms");
        for (String role : List.of("BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT")) {
            UUID k = item(owner, null, "K " + role, null, "Tablet", null);
            UUID d = item(owner, null, "D " + role, null, "Tablet", null);
            mvc.perform(post(MERGE).header("Authorization", staffBearer(owner, role))
                    .contentType(MediaType.APPLICATION_JSON).content(body(k, d, 0, 0)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            assertThat(count(owner, "select count(*) from item where merged_into_id is not null")).isZero();
        }
        mvc.perform(post(MERGE).contentType(MediaType.APPLICATION_JSON)
                .content(body(Uuids.v7(), Uuids.v7(), 0, 0))).andExpect(status().isUnauthorized());

        UUID k = item(owner, null, "Keep", null, "Tablet", null);
        UUID d = item(owner, null, "Dup", null, "Tablet", null);
        mvc.perform(post(MERGE).header("Authorization", staffBearer(owner, "INVENTORY_MANAGER"))
                .contentType(MediaType.APPLICATION_JSON).content(body(k, d, 0, 0))).andExpect(status().isOk());
        UUID k2 = item(owner, null, "Keep 2", null, "Tablet", null);
        UUID d2 = item(owner, null, "Dup 2", null, "Tablet", null);
        merge(owner, k2, d2, 0, 0).andExpect(status().isOk());
    }

    @Test
    void databaseConstraints() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "mergedb", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "mergedbb", "items-terms");
        UUID one = item(a, null, "One", null, "Tablet", null);
        UUID two = item(a, null, "Two", null, "Tablet", null);
        UUID other = item(b, null, "Other tenant", null, "Tablet", null);

        // Not into itself.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                update item set is_active = false, merged_into_id = id, merged_at = now() where id = ?""", one)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_item_merged_not_self");
        // Not into another tenant's item (composite foreign key).
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                update item set is_active = false, merged_into_id = ?, merged_at = now() where id = ?""", other, two)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("fk_item_merged_into");
        // A merged item is inactive and carries its time.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                update item set merged_into_id = ?, merged_at = now() where id = ?""", one, two)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_item_merged_state");
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                update item set is_active = false, merged_into_id = ? where id = ?""", one, two)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_item_merged_state");
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions merge(SignedUp who, UUID keep, UUID merge, long keepVersion, long mergeVersion)
            throws Exception {
        return call(post(MERGE).contentType(MediaType.APPLICATION_JSON)
                .content(body(keep, merge, keepVersion, mergeVersion)), who);
    }

    private String body(UUID keep, UUID merge, long keepVersion, long mergeVersion) {
        return "{\"keepId\":\"%s\",\"mergeId\":\"%s\",\"keepVersion\":%d,\"mergeVersion\":%d}".formatted(keep, merge,
                keepVersion, mergeVersion);
    }

    private Map<String, Object> auditOf(SignedUp who, UUID id) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForMap("""
                select action, summary, before::text as before, after::text as after from audit_log
                 where entity_type = 'ITEM' and action = 'MERGE' and entity_id = ?""", id.toString()));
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

    private UUID item(SignedUp owner, String code, String name, UUID manufacturerId, String dosageForm,
            String schedule) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, manufacturer_id, dosage_form, schedule, created_at,
                                  updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, owner.tenantId(), code, name, manufacturerId, dosageForm, schedule, now, now));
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
