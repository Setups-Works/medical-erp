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
import java.util.List;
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
 * Bundles / kits (/masters/items/bundles, CAT-26) on PostgreSQL 17: create with an Idempotency-Key, the component rules
 * (count from configuration, no duplicates, active and not discontinued, never another business's medicine), unique name /
 * code / barcode, If-Match updates, unchanged saves writing nothing, deactivate and reactivate, the "used in bundles"
 * lookup, audit, database constraints, permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.catalog.bundle.max-components=4"
})
@AutoConfigureMockMvc
class BundleIntegrationTest {

    private static final String URL = "/api/v1/item-bundles";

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
    void bundleRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bundleowner", "items-terms");
        UUID bandage = item(owner, "BND", "Crepe bandage", true, false);
        UUID gauze = item(owner, "GZ", "Gauze roll", true, false);
        UUID tape = item(owner, "TP", "Surgical tape", true, false);
        UUID scissors = item(owner, "SC", "Scissors", true, false);
        UUID extra = item(owner, "EX", "Cotton wool", true, false);
        UUID gone = item(owner, "OLD", "Old plaster", false, false);
        UUID stopped = item(owner, "STP", "Stopped lint", true, true);

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.counts.active").value(0)).andExpect(jsonPath("$.counts.inactive").value(0))
                .andExpect(jsonPath("$.size").value(25));
        call(get(URL + "/options"), owner).andExpect(jsonPath("$.minComponents").value(2))
                .andExpect(jsonPath("$.maxComponents").value(4));

        // Create: text tidied, active, version 0, components in the order sent, with the medicine names.
        String key = UUID.randomUUID().toString();
        String body = bundle("  Dressing   kit ", " kit-01 ", " 8901234 ", comp(bandage, "2"), comp(gauze, "0.5"));
        String res = postJson(owner, body, key).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Dressing kit")).andExpect(jsonPath("$.code").value("kit-01"))
                .andExpect(jsonPath("$.barcode").value("8901234")).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.components.length()").value(2))
                .andExpect(jsonPath("$.components[0].itemName").value("Crepe bandage"))
                .andExpect(jsonPath("$.components[0].qty").value("2"))
                .andExpect(jsonPath("$.components[1].qty").value("0.5"))
                .andExpect(jsonPath("$.components[1].itemActive").value(true)).andReturn().getResponse()
                .getContentAsString();
        UUID kit = UUID.fromString(JsonPath.read(res, "$.id"));

        // The same Idempotency-Key returns the same bundle (200, replayed); with a different bundle it is a client bug.
        postJson(owner, body, key).andExpect(status().isOk()).andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(kit.toString()));
        postJson(owner, bundle("Other kit", null, null, comp(bandage, "1"), comp(tape, "1")), key)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));
        assertThat(count(owner, "select count(*) from item_bundle")).isEqualTo(1);

        // Optional code and barcode.
        postJson(owner, bundle("First aid", "  ", "", comp(tape, "1"), comp(scissors, "1"), comp(extra, "10")), null)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.barcode").doesNotExist());

        // Field errors (all at once): blank name, bad code, bad barcode, bad quantity, no components list.
        postJson(owner, "{\"name\":\" \",\"code\":\"A B\",\"barcode\":\"ab\",\"components\":[{\"itemId\":\"" + tape
                + "\",\"qty\":\"1.00001\"}]}", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("NOT_BLANK"))
                .andExpect(jsonPath("$.errors[?(@.field == 'code')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'barcode')].code").value("PATTERN"))
                .andExpect(jsonPath("$.errors[?(@.field == 'components[0].qty')].code").value("PATTERN"));
        postJson(owner, "{\"name\":\"No parts\"}", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("components"));
        postJson(owner, bundle("Zero", null, null, comp(tape, "0"), comp(gauze, "1")), null)
                .andExpect(status().isBadRequest());
        postJson(owner, bundle("Big", null, null, comp(tape, "100000"), comp(gauze, "1")), null)
                .andExpect(status().isBadRequest());
        postJson(owner, bundle("Four dp", null, null, comp(tape, "1.2345"), comp(gauze, "99999.9999")), null)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.components[0].qty").value("1.2345"));

        // Component rules: at least 2 (config), at most max (4 here), no repeats, usable medicines only.
        postJson(owner, bundle("Single", null, null, comp(tape, "1")), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENTS_COUNT"));
        postJson(owner, bundle("Empty", null, null), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENTS_COUNT"));
        postJson(owner, bundle("Too many", null, null, comp(bandage, "1"), comp(gauze, "1"), comp(tape, "1"),
                comp(scissors, "1"), comp(extra, "1")), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENTS_COUNT"))
                .andExpect(jsonPath("$.detail").value("A bundle can have at most 4 medicines."));
        postJson(owner, bundle("Repeat", null, null, comp(tape, "1"), comp(gauze, "1"), comp(tape, "2")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_DUPLICATE"))
                .andExpect(jsonPath("$.field").value("components[2].itemId"));
        postJson(owner, bundle("Inactive part", null, null, comp(tape, "1"), comp(gone, "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"))
                .andExpect(jsonPath("$.field").value("components[1].itemId"));
        postJson(owner, bundle("Stopped part", null, null, comp(stopped, "1"), comp(tape, "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"));
        postJson(owner, bundle("Ghost part", null, null, comp(tape, "1"), comp(UUID.randomUUID(), "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"));
        // A bundle is not an item, so it can't be a component of another bundle or of itself.
        postJson(owner, bundle("Nested", null, null, comp(tape, "1"), comp(kit, "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"));

        // Unique name (any case, spaces folded), code (also against medicine codes) and barcode (also medicine barcodes).
        postJson(owner, bundle(" DRESSING KIT", null, null, comp(tape, "1"), comp(gauze, "1")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_NAME_TAKEN"));
        postJson(owner, bundle("Kit B", "KIT-01", null, comp(tape, "1"), comp(gauze, "1")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_CODE_TAKEN"));
        postJson(owner, bundle("Kit C", "bnd", null, comp(tape, "1"), comp(gauze, "1")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_CODE_TAKEN"));
        postJson(owner, bundle("Kit D", null, "8901234", comp(tape, "1"), comp(gauze, "1")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_BARCODE_TAKEN"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                values (?, ?, ?, 'ITEMBC1', 'OTHER', now(), now())""", Uuids.v7(), owner.tenantId(), tape));
        postJson(owner, bundle("Kit E", null, "itembc1", comp(tape, "1"), comp(gauze, "1")), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_BARCODE_TAKEN"));

        // Get, list, search (name, code, barcode, component name), tabs.
        call(get(URL + "/" + kit), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.components[1].itemCode").value("GZ"));
        call(get(URL + "/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_NOT_FOUND"));
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.counts.active").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Dressing kit"));
        call(get(URL + "?q=kit-01"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=8901"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=scissors"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("First aid"));
        call(get(URL + "?q=%25"), owner).andExpect(jsonPath("$.totalItems").value(0)); // literal %, not a wildcard
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));

        // Update an ACTIVE bundle: components replaced, version 1, only changed values in the audit.
        putJson(owner, kit, 0, update("Dressing kit", "KIT-01", "8901234", true, comp(bandage, "3"), comp(tape, "1"),
                comp(gauze, "0.5"))).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.components.length()").value(3))
                .andExpect(jsonPath("$.components[0].qty").value("3"))
                .andExpect(jsonPath("$.components[1].itemName").value("Surgical tape")).andExpect(jsonPath("$.version").value(1));
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'ITEM_BUNDLE' and action = 'UPDATE' "
                        + "and entity_id = ? order by at limit 1", String.class, kit.toString()));
        assertThat(after).contains("Surgical tape x 1").doesNotContain("\"name\"").doesNotContain("barcode");

        // Unchanged save (same values, spaces and case aside): no new version, no audit entry.
        long audits = count(owner, "select count(*) from audit_log where entity_type = 'ITEM_BUNDLE'");
        putJson(owner, kit, 1, update("  Dressing  kit ", " KIT-01", "8901234", true, comp(bandage, "3.0"),
                comp(tape, "1"), comp(gauze, "0.50"))).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM_BUNDLE'")).isEqualTo(audits);
        // Only the order of the components changed: that is a change.
        putJson(owner, kit, 1, update("Dressing kit", "KIT-01", "8901234", true, comp(tape, "1"), comp(bandage, "3"),
                comp(gauze, "0.5"))).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.components[0].itemName").value("Surgical tape"));

        // Stale version 409, missing If-Match 428, unreadable 400, taken name 409, bad count 422, unknown 404.
        putJson(owner, kit, 0, update("Dressing kit", null, null, true, comp(tape, "1"), comp(gauze, "1")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + kit).contentType(MediaType.APPLICATION_JSON)
                .content(update("Dressing kit", null, null, true, comp(tape, "1"), comp(gauze, "1"))), owner)
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(put(URL + "/" + kit).header("If-Match", "bogus").contentType(MediaType.APPLICATION_JSON)
                .content(update("Dressing kit", null, null, true, comp(tape, "1"), comp(gauze, "1"))), owner)
                .andExpect(status().isBadRequest());
        putJson(owner, kit, 2, update("first aid", null, null, true, comp(tape, "1"), comp(gauze, "1")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_NAME_TAKEN"));
        putJson(owner, kit, 2, update("Dressing kit", null, null, true, comp(tape, "1")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENTS_COUNT"));
        putJson(owner, kit, 2, update("Dressing kit", null, null, true, comp(tape, "1"), comp(gone, "1")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"));
        putJson(owner, kit, 2, "{\"name\":\"Dressing kit\",\"components\":[]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'active')].code").value("NOT_NULL"));
        call(put(URL + "/" + UUID.randomUUID()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON)
                .content(update("X", null, null, true, comp(tape, "1"), comp(gauze, "1"))), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_NOT_FOUND"));

        // A medicine used by active bundles: listed, never blocked.
        call(get(URL + "/by-item/" + tape), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3)).andExpect(jsonPath("$.items[0].name").value("Dressing kit"));
        call(get(URL + "/by-item/" + scissors), owner).andExpect(jsonPath("$.items.length()").value(1));
        call(get(URL + "/by-item/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        // A component becoming inactive later is allowed (the medicine edit is not blocked) ...
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set is_active = false where id = ?", scissors));
        call(get(URL + "/" + kit), owner).andExpect(status().isOk());
        // ... and the bundle that used it still saves its other changes (old component kept), but not a NEW bad one.
        UUID firstAid = UUID.fromString(JsonPath.read(call(get(URL + "?q=first"), owner).andReturn().getResponse()
                .getContentAsString(), "$.items[0].id"));
        call(get(URL + "/" + firstAid), owner).andExpect(jsonPath("$.components[1].itemActive").value(false));
        putJson(owner, firstAid, 0, update("First aid kit", null, null, true, comp(tape, "1"), comp(scissors, "1"),
                comp(extra, "10"))).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("First aid kit"));

        // Deactivate keeps the bundle and its components (history), even with an unusable component.
        putJson(owner, firstAid, 1, update("First aid kit", null, null, false, comp(tape, "1"), comp(scissors, "1"),
                comp(extra, "10"))).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.components.length()").value(3));
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.counts.active").value(2)).andExpect(jsonPath("$.counts.inactive").value(1));
        call(get(URL + "?active=true&q=scissors"), owner).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.counts.inactive").value(1));
        call(get(URL + "/by-item/" + extra), owner).andExpect(jsonPath("$.items.length()").value(0)); // inactive: not listed
        // Reactivating checks every component again: the scissors are inactive.
        putJson(owner, firstAid, 2, update("First aid kit", null, null, true, comp(tape, "1"), comp(scissors, "1"),
                comp(extra, "10"))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"))
                .andExpect(jsonPath("$.field").value("components[1].itemId"));
        putJson(owner, firstAid, 2, update("First aid kit", null, null, true, comp(tape, "1"), comp(bandage, "1"),
                comp(extra, "10"))).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));

        // Audit: 3 creates + the real updates, never a delete; the name of the entity is the bundle.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM_BUNDLE' and action = 'CREATE'"))
                .isEqualTo(3);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'ITEM_BUNDLE' and action = 'DELETE'"))
                .isZero();

        // The database holds the shape.
        assertRefused(owner, "update item_bundle set name = '   ' where id = ?", kit);
        assertRefused(owner, "update item_bundle set code = 'a b' where id = ?", kit);
        assertRefused(owner, "update item_bundle set barcode = 'ab' where id = ?", kit);
        assertRefused(owner, "update item_bundle set name = 'first aid kit' where id = ?", kit);
        assertRefused(owner, "update item_bundle_line set qty = 0 where bundle_id = ?", kit);
        assertRefused(owner, "update item_bundle_line set qty = 100000 where bundle_id = ?", kit);
        assertRefused(owner, "insert into item_bundle_line (bundle_id, item_id, tenant_id, line_no, qty, created_at, "
                + "updated_at) select bundle_id, item_id, tenant_id, 9, 1, now(), now() from item_bundle_line "
                + "where bundle_id = ? limit 1", kit); // the same medicine twice in one bundle
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bundlea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bundleb", "items-terms");
        UUID a1 = item(a, "A1", "A one", true, false);
        UUID a2 = item(a, "A2", "A two", true, false);
        UUID b1 = item(b, "B1", "B one", true, false);
        UUID b2 = item(b, "B2", "B two", true, false);
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, bundle("Shared", "SHARED", null, comp(a1, "1"),
                comp(a2, "2")), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
                "$.id"));

        // Tenant B sees none of it, can't change it, can't use A's medicines, and may reuse the name and code.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=shared"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=A+one"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/" + idA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_NOT_FOUND"));
        putJson(b, idA, 0, update("Taken over", null, null, true, comp(b1, "1"), comp(b2, "1")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_NOT_FOUND"));
        call(get(URL + "/by-item/" + a1), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        postJson(b, bundle("Steal", null, null, comp(a1, "1"), comp(b1, "1")), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_BUNDLE_COMPONENT_INVALID"));
        postJson(b, bundle("Shared", "SHARED", null, comp(b1, "1"), comp(b2, "1")), null).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Shared"));
        call(get(URL + "/by-item/" + a1), a).andExpect(jsonPath("$.items.length()").value(1));
        // The database refuses a line pointing at another tenant's medicine (composite foreign key).
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into item_bundle_line (bundle_id, item_id, tenant_id, line_no, qty, created_at, updated_at)
                values (?, ?, ?, 5, 1, now(), now())""", idA, b1, a.tenantId()))).isInstanceOf(Exception.class);

        // catalog.bundle.view and .manage: OWNER and INVENTORY_MANAGER only.
        String im = staffBearer(a, "INVENTORY_MANAGER");
        mvc.perform(get(URL).header("Authorization", im)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(post(URL).header("Authorization", im).contentType(MediaType.APPLICATION_JSON)
                .content(bundle("By manager", null, null, comp(a1, "1"), comp(a2, "1")))).andExpect(status().isCreated());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/by-item/" + a1).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(bundle("Nope", null, null, comp(a1, "1"), comp(a2, "1")))).andExpect(status().isForbidden());
            mvc.perform(put(URL + "/" + idA).header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(update("Shared", null, null, true, comp(a1, "1"), comp(a2, "1"))))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private static String comp(UUID item, String qty) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\"}".formatted(item, qty);
    }

    private static String bundle(String name, String code, String barcode, String... components) {
        return "{\"name\":\"%s\"%s%s,\"components\":[%s]}".formatted(name,
                code == null ? "" : ",\"code\":\"" + code + "\"", barcode == null ? "" : ",\"barcode\":\"" + barcode + "\"",
                String.join(",", List.of(components)));
    }

    private static String update(String name, String code, String barcode, boolean active, String... components) {
        return "{\"name\":\"%s\"%s%s,\"active\":%s,\"components\":[%s]}".formatted(name,
                code == null ? "" : ",\"code\":\"" + code + "\"", barcode == null ? "" : ",\"barcode\":\"" + barcode + "\"",
                active, String.join(",", List.of(components)));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json, String idempotencyKey) throws Exception {
        MockHttpServletRequestBuilder req = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (idempotencyKey != null) {
            req = req.header("Idempotency-Key", idempotencyKey);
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

    /** A medicine straight into the table (the Add medicine API is not the point here). */
    private UUID item(SignedUp who, String code, String name, boolean active, boolean discontinued) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, is_active, discontinued_at, discontinued_reason,
                                  created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, who.tenantId(), code, name, active,
                discontinued ? java.sql.Date.valueOf(java.time.LocalDate.now().minusDays(1)) : null,
                discontinued ? "Maker stopped" : null, now, now));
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
