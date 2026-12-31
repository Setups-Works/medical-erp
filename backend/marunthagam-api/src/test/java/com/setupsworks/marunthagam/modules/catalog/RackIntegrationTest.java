package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
 * Rack management (/inventory/racks, CAT-07) on PostgreSQL 17: codes stored upper-case and unique per branch (the same
 * code may exist in another branch), field errors all at once, If-Match updates, unchanged saves writing nothing,
 * branch checks, the list filters, audit, database constraints, permissions and cross-tenant isolation. Synthetic data.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class RackIntegrationTest {

    private static final String URL = "/api/v1/racks";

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

    private record Branches(UUID main, UUID second) {
    }

    @Test
    void rackRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rackowner", "items-terms");
        Branches br = branches(owner);

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.size").value(50));

        // Create: code trimmed and upper-cased, text tidied, active, version 0, the branch name comes back.
        String res = postJson(owner, rack(br.main(), " a-01 ", "  Front   shelf ", "Top  bin, left"))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.code").value("A-01")).andExpect(jsonPath("$.name").value("Front shelf"))
                .andExpect(jsonPath("$.note").value("Top bin, left")).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.branchId").value(br.main().toString()))
                .andExpect(jsonPath("$.branchName").value("Main shop")).andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        UUID a01 = UUID.fromString(JsonPath.read(res, "$.id"));
        postJson(owner, rack(br.main(), "COLD/2", "Cold room", null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.note").doesNotExist());
        postJson(owner, rack(br.main(), "B1", "Back shelf", "   ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.note").doesNotExist()); // a blank note is no note

        // Unique per branch in any case; the same code is fine in another branch.
        postJson(owner, rack(br.main(), "a-01", "Other name", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_RACK_CODE_TAKEN"));
        postJson(owner, rack(br.second(), "a-01", "Front shelf", null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.branchName").value("Second shop"));

        // Field errors, all at once: bad code, blank name, long note, missing branch.
        postJson(owner, "{\"code\":\"A 01\",\"name\":\"  \",\"note\":\"" + "x".repeat(201) + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(4))
                .andExpect(jsonPath("$.errors[?(@.field == 'code')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'note')].code").value("SIZE"))
                .andExpect(jsonPath("$.errors[?(@.field == 'branchId')].code").value("NOT_NULL"));
        postJson(owner, rack(br.main(), "ABCDEFGHIJKLMNOPQRSTU", "Too long", null)) // 21 characters
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("code"));
        postJson(owner, rack(br.main(), "OK1", "x".repeat(81), null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        postJson(owner, rack(br.main(), "OK1", "Bad\\u0007name", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        postJson(owner, rack(br.main(), "OK1", "Edge", "x".repeat(200))).andExpect(status().isCreated());

        // A branch that doesn't exist is 404 with its own code.
        postJson(owner, rack(UUID.randomUUID(), "Z1", "Nowhere", null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BRANCH_NOT_FOUND"));

        // List: branch, q (code or name, starting-with first), status, paging.
        call(get(URL + "?branchId=" + br.second()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BRANCH_NOT_FOUND"));
        call(get(URL + "?q=cold"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].code").value("COLD/2"));
        call(get(URL + "?q=shelf&branchId=" + br.main()), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].code").value("A-01")); // "Front shelf" and "Back shelf", by code
        call(get(URL + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // literal %, not a wildcard
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());

        // Update under If-Match; an unchanged save keeps the version and writes no audit entry.
        putJson(owner, a01, 0, update("a-01", "Front shelf (left)", null, true)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.name").value("Front shelf (left)"))
                .andExpect(jsonPath("$.note").doesNotExist()).andExpect(jsonPath("$.branchName").value("Main shop"));
        long audits = count(owner, "select count(*) from audit_log where entity_type = 'RACK'");
        putJson(owner, a01, 1, update(" A-01 ", "Front shelf (left)", "  ", true)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'RACK'")).isEqualTo(audits);

        // Stale version 409, missing If-Match 428, unreadable If-Match 400, code clash with a sibling 409.
        putJson(owner, a01, 0, update("A-01", "Old", null, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + a01).contentType(MediaType.APPLICATION_JSON).content(update("A-01", "Old", null, true)),
                owner).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(put(URL + "/" + a01).header("If-Match", "bogus").contentType(MediaType.APPLICATION_JSON)
                .content(update("A-01", "Old", null, true)), owner).andExpect(status().isBadRequest());
        putJson(owner, a01, 1, update("b1", "Front shelf (left)", null, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_RACK_CODE_TAKEN"));
        putJson(owner, a01, 1, "{\"code\":\"A-01\",\"name\":\"Front\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("active"));
        call(put(URL + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("Z1", "Nope", null, true)), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_RACK_NOT_FOUND"));

        // Make inactive (never deleted, never moved) and filter by status.
        putJson(owner, a01, 1, update("A-01", "Front shelf (left)", null, false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(2));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(4));

        // Audit: 5 creates + 2 real updates, only the changed values on update.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'RACK'")).isEqualTo(7);
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'RACK' and action = 'UPDATE' and entity_id = ? "
                        + "order by at limit 1", String.class, a01.toString()));
        assertThat(after).contains("Front shelf (left)").doesNotContain("code");

        // The database holds the shape: upper-case code, 1-20 characters, a name, one code per branch.
        assertRefused(owner, "update rack set code = 'a-01' where id = ?", a01);
        assertRefused(owner, "update rack set code = '' where id = ?", a01);
        assertRefused(owner, "update rack set code = 'A B' where id = ?", a01);
        assertRefused(owner, "update rack set name = '   ' where id = ?", a01);
        assertRefused(owner, "update rack set shelf_note = ' padded ' where id = ?", a01);
        assertRefused(owner, "update rack set code = 'B1' where id = ?", a01);
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "racksa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "racksb", "items-terms");
        Branches ba = branches(a);
        Branches bb = branches(b);
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, rack(ba.main(), "SHARED", "Shared", null))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Tenant B sees none of it, can't change it, can't put a rack in A's branch, and may reuse the code.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=shared"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?branchId=" + ba.main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BRANCH_NOT_FOUND"));
        putJson(b, idA, 0, update("SHARED", "Taken over", null, true)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_RACK_NOT_FOUND"));
        postJson(b, rack(ba.main(), "SHARED", "Into A's branch", null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BRANCH_NOT_FOUND"));
        postJson(b, rack(bb.main(), "SHARED", "Mine", null)).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Shared"));
        // The database refuses a rack pointing at another tenant's branch (composite foreign key).
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into rack (id, tenant_id, branch_id, code, name, created_at, updated_at)
                values (?, ?, ?, 'X1', 'X', now(), now())""", Uuids.v7(), a.tenantId(), bb.main())))
                .isInstanceOf(Exception.class);

        // catalog.rack.view: OW BM IM PH. catalog.rack.manage: OW IM. The billing operator has neither.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        String billing = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        for (String role : new String[] { "PHARMACIST", "BRANCH_MANAGER", "BILLING_OPERATOR" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(rack(ba.main(), "NEW1", "New", null))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(put(URL + "/" + idA).header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content(update("SHARED", "Edited", null, true)))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(URL).header("Authorization", staffBearer(a, "INVENTORY_MANAGER"))
                .contentType(MediaType.APPLICATION_JSON).content(rack(ba.main(), "NEW1", "New", null)))
                .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- helpers

    private static String rack(UUID branch, String code, String name, String note) {
        return "{\"branchId\":\"%s\",\"code\":\"%s\",\"name\":\"%s\"%s}".formatted(branch, code, name,
                note == null ? "" : ",\"note\":\"" + note + "\"");
    }

    private static String update(String code, String name, String note, boolean active) {
        return "{\"code\":\"%s\",\"name\":\"%s\",\"active\":%s%s}".formatted(code, name, active,
                note == null ? "" : ",\"note\":\"" + note + "\"");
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

    /** Medicines on racks (CAT-07): put, move within the branch, take off, count, and a full rack that can't be made inactive. */
    @Test
    void medicinesAreKeptOnOneRackPerBranch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rackitems", "items-terms");
        Branches br = branches(owner);
        String a = JsonPath.read(postJson(owner, rack(br.main(), "A-01", "Front", null)).andReturn().getResponse().getContentAsString(), "$.id");
        String b = JsonPath.read(postJson(owner, rack(br.main(), "B-01", "Back", null)).andReturn().getResponse().getContentAsString(), "$.id");
        String s = JsonPath.read(postJson(owner, rack(br.second(), "S-01", "Second", null)).andReturn().getResponse().getContentAsString(), "$.id");
        UUID one = item(owner, "Rack Tablet");
        UUID two = item(owner, "Rack Syrup");
        String both = "{\"itemIds\":[\"%s\",\"%s\"]}".formatted(one, two);

        call(post(URL + "/" + a + "/items").contentType(MediaType.APPLICATION_JSON).content(both), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.placed").value(2)).andExpect(jsonPath("$.rack.itemCount").value(2));
        call(post(URL + "/" + a + "/items").contentType(MediaType.APPLICATION_JSON).content(both), owner).andExpect(jsonPath("$.placed").value(0));
        // One moves to the back rack of the same branch; the other branch keeps its own.
        String moved = "{\"itemIds\":[\"%s\"]}".formatted(one);
        call(post(URL + "/" + b + "/items").contentType(MediaType.APPLICATION_JSON).content(moved), owner).andExpect(jsonPath("$.placed").value(1));
        call(post(URL + "/" + s + "/items").contentType(MediaType.APPLICATION_JSON).content(moved), owner).andExpect(jsonPath("$.placed").value(1));
        call(get(URL + "/" + a + "/items"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Rack Syrup"));
        call(get(URL + "/of-item/" + one), owner).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.items[0].rackCode").value("B-01"))
                .andExpect(jsonPath("$.items[1].rackCode").value("S-01"));

        // A rack with medicines stays active; an unknown medicine changes nothing.
        String off = "{\"code\":\"A-01\",\"name\":\"Front\",\"active\":false}";
        call(put(URL + "/" + a).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_RACK_NOT_EMPTY"));
        call(post(URL + "/" + a + "/items").contentType(MediaType.APPLICATION_JSON).content("{\"itemIds\":[\"%s\",\"%s\"]}".formatted(one, Uuids.v7())), owner)
                .andExpect(status().isNotFound());
        call(post(URL + "/" + a + "/items").contentType(MediaType.APPLICATION_JSON).content("{\"itemIds\":[]}"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/" + b + "/items"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(delete(URL + "/" + a + "/items/" + two), owner).andExpect(status().isNoContent());
        call(put(URL + "/" + a).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off), owner).andExpect(status().isOk());
        call(post(URL + "/" + a + "/items").contentType(MediaType.APPLICATION_JSON).content(moved), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATALOG_RACK_INACTIVE"));

        // Another business, and a role that may only look.
        SignedUp other = CrossTenantSupport.signUp(mvc, "rackitems2", "items-terms");
        call(get(URL + "/" + b + "/items"), other).andExpect(status().isNotFound());
        call(post(URL + "/" + b + "/items").contentType(MediaType.APPLICATION_JSON).content(moved), other).andExpect(status().isNotFound());
        call(delete(URL + "/" + b + "/items/" + one), other).andExpect(status().isNotFound());
        call(get(URL + "/of-item/" + one), other).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(post(URL + "/" + b + "/items").header("Authorization", staffBearer(owner, "PHARMACIST")).contentType(MediaType.APPLICATION_JSON).content(moved))
                .andExpect(status().isForbidden());
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, composition, hsn_code, dosage_form, pack_type, pack_quantity, pack_label, is_active, created_at, updated_at)
                values (?, ?, ?, ?, 'Paracetamol 500 mg', '30049099', 'TABLET', 'STRIP', 10, 'Strip of 10', true, now(), now())""", id, who.tenantId(), name.toUpperCase().replace(" ", "-"), name));
        return id;
    }

    private void assertRefused(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(Exception.class);
    }

    /** A company with two branches straight into the tables (the onboarding API is not the point here). */
    private Branches branches(SignedUp who) {
        UUID company = Uuids.v7();
        Branches br = new Branches(Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    br.main(), who.tenantId(), company);
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    br.second(), who.tenantId(), company);
            return null;
        });
        return br;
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
