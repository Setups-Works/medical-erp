package com.setupsworks.marunthagam.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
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
 * Low stock (/inventory/low-stock, INV-06) and reorder levels on PostgreSQL 17: set / change / remove with ETag and
 * If-Match, every validation, LOW / OUT / OK states over summed batches, the views, the suggested order quantity,
 * filters, paging, the Inventory dashboard tile, the database constraints, permissions and another tenant's data.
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
class LowStockIntegrationTest {

    private static final String LOW = "/api/v1/stock/low-stock";
    private static final String LEVELS = "/api/v1/stock/reorder-levels";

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

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private static String level(UUID branch, String min, String max, String reorder) {
        return """
                {"branchId":"%s","minQty":%s,"maxQty":%s,"reorderQty":%s}""".formatted(branch, quote(min), quote(max),
                quote(reorder));
    }

    private static String quote(String v) {
        return v == null ? "null" : "\"" + v + "\"";
    }

    private ResultActions save(SignedUp who, UUID item, String ifMatch, String body) throws Exception {
        MockHttpServletRequestBuilder req = put(LEVELS + "/" + item).contentType(MediaType.APPLICATION_JSON)
                .content(body).header("Authorization", who.bearer());
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    @Test
    void aLevelIsCreatedChangedAndRemovedWithIfMatch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lvl", "items-terms");
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Item A", "AAA");

        // Create: no If-Match, 201, ETag = version 0, quantities as 4-decimal text.
        save(owner, item, null, level(br.main(), "10", "50", "20")).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().string("Location", LEVELS + "/" + item + "?branchId=" + br.main()))
                .andExpect(jsonPath("$.itemId").value(item.toString())).andExpect(jsonPath("$.itemCode").value("AAA"))
                .andExpect(jsonPath("$.itemName").value("Item A")).andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.minQty").value("10.0000")).andExpect(jsonPath("$.maxQty").value("50.0000"))
                .andExpect(jsonPath("$.reorderQty").value("20.0000")).andExpect(jsonPath("$.version").value(0));

        // An existing level needs If-Match: 428 without, 409 when stale, 400 when unreadable.
        save(owner, item, null, level(br.main(), "12", "50", "20")).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        save(owner, item, "\"7\"", level(br.main(), "12", "50", "20")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        save(owner, item, "abc", level(br.main(), "12", "50", "20")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_IF_MATCH_INVALID"));

        // Change: 200, new version; max and reorder can be cleared; the same values change nothing.
        save(owner, item, "\"0\"", level(br.main(), "12", null, null)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.minQty").value("12.0000"))
                .andExpect(jsonPath("$.maxQty").doesNotExist()).andExpect(jsonPath("$.reorderQty").doesNotExist());
        save(owner, item, "\"1\"", level(br.main(), "12.0000", null, null)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""));
        // One level per medicine and branch: the second branch is a separate create.
        save(owner, item, null, level(br.second(), "3.5", null, "8")).andExpect(status().isCreated());

        // Audited: create, change, create.
        Integer audits = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'ITEM_BRANCH_SETTING' and tenant_id = ?",
                Integer.class, owner.tenantId()));
        assertThat(audits).isEqualTo(3);

        // The list: version is the If-Match; filters and the page envelope.
        call(get(LEVELS), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.totalPages").value(1)).andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].version").value(1)).andExpect(jsonPath("$.items[1].branchName").value("Second shop"));
        call(get(LEVELS + "?branchId=" + br.second()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].reorderQty").value("8.0000"));
        call(get(LEVELS + "?q=aaa"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(LEVELS + "?q=zzz"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(LEVELS + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(LEVELS + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(LEVELS + "?size=1&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(LEVELS + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(LEVELS + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(LEVELS + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));

        // Remove: If-Match required (428), stale is 409, then 204; a second remove is 404; a stale tag on a removed level is 409.
        String url = LEVELS + "/" + item + "?branchId=" + br.main();
        call(delete(url), owner).andExpect(status().isPreconditionRequired());
        call(delete(url).header("If-Match", "\"0\""), owner).andExpect(status().isConflict());
        call(delete(url).header("If-Match", "\"1\""), owner).andExpect(status().isNoContent());
        call(delete(url).header("If-Match", "\"1\""), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_REORDER_LEVEL_NOT_FOUND"));
        save(owner, item, "\"1\"", level(br.main(), "12", null, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(get(LEVELS), owner).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void everyFieldIsValidated() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lvlval", "items-terms");
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Item V", "VVV");

        // Shape (Bean Validation): COMMON_VALIDATION_FAILED with errors[] naming the field.
        for (String bad : new String[] { "-1", "abc", "1.00001", "", "1e3", "+5", "123456789012345" }) {
            save(owner, item, null, level(br.main(), bad, null, null)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("minQty"));
        }
        save(owner, item, null, level(br.main(), "1", "x", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("maxQty"));
        save(owner, item, null, level(br.main(), "1", null, "-2")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reorderQty"));
        save(owner, item, null, "{\"branchId\":\"%s\"}".formatted(br.main())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("minQty"));
        save(owner, item, null, "{\"minQty\":\"1\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("branchId"));
        save(owner, item, null, "not json").andExpect(status().isBadRequest());

        // Rules (domain): maximum under minimum and a zero reorder quantity are 422 with their own codes.
        save(owner, item, null, level(br.main(), "10", "9.9999", null)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_REORDER_MAX_BELOW_MIN"));
        save(owner, item, null, level(br.main(), "10", null, "0")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVENTORY_REORDER_QTY_INVALID"));
        // Zero minimum and equal maximum are allowed.
        save(owner, item, null, level(br.main(), "0", "0", null)).andExpect(status().isCreated());

        // Existence: unknown medicine and branch are 404 (also the other tenant's, see the cross-tenant test).
        save(owner, UUID.randomUUID(), null, level(br.main(), "1", null, null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        save(owner, item, null, level(UUID.randomUUID(), "1", null, null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(delete(LEVELS + "/" + UUID.randomUUID() + "?branchId=" + br.main()).header("If-Match", "\"0\""), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        call(delete(LEVELS + "/" + item).header("If-Match", "\"0\""), owner).andExpect(status().isBadRequest());
    }

    @Test
    void theDatabaseRefusesWhatTheCodeShouldNeverSend() {
        SignedUp owner = null;
        try {
            owner = CrossTenantSupport.signUp(mvc, "lvldb", "items-terms");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Item D", "DDD");
        SignedUp who = owner;
        String insert = """
                insert into item_branch_setting (id, tenant_id, branch_id, item_id, min_qty, max_qty, reorder_qty,
                                                 created_at, updated_at)
                values (?, ?, ?, ?, ?::numeric, ?::numeric, ?::numeric, now(), now())""";
        for (String[] bad : new String[][] { { "-1", null, null }, { "10", "9", null }, { "1", null, "0" },
                { "1", null, "-3" }, { "100000000000000", null, null } }) {
            assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(insert,
                    UUID.randomUUID(), who.tenantId(), br.main(), item, bad[0], bad[1], bad[2])))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(insert, UUID.randomUUID(), who.tenantId(),
                br.main(), item, "1", null, null));
        // Unique per (tenant, branch, medicine).
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(insert,
                UUID.randomUUID(), who.tenantId(), br.main(), item, "2", null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
        // A medicine of nobody's tenant is refused by the composite foreign key.
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(insert,
                UUID.randomUUID(), who.tenantId(), br.second(), UUID.randomUUID(), "2", null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void statesViewsSuggestionsAndTheSummary() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lowlist", "items-terms");
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        UUID a = fx.item(owner, "Item A", "AAA");
        UUID b = fx.item(owner, "Item B", "BBB");
        UUID c = fx.item(owner, "Item C", "CCC");
        UUID d = fx.item(owner, "Item D", "DDD");
        UUID e = fx.item(owner, "Item E", "EEE");
        UUID f = fx.item(owner, "Item F", "FFF");

        // A: on hand 1 + 3 = 4 over two batches in Main; its other branch has 100 which does not count here.
        fx.stocked(owner, br.main(), a, "A1", "1", "1");
        fx.stocked(owner, br.main(), a, "A2", "3", "1");
        fx.stocked(owner, br.second(), a, "A3", "100", "1");
        // B: 0.0001 on hand (plus an empty batch); C: no batch at all; D: plenty; E: low but NO level; F: exactly the minimum.
        fx.stocked(owner, br.main(), b, "B1", "0.0001", "1");
        fx.balance(owner, br.main(), fx.batch(owner, br.main(), b, "B0", "1", null), "0");
        fx.stocked(owner, br.main(), d, "D1", "50", "1");
        fx.stocked(owner, br.main(), e, "E1", "1", "1");
        fx.stocked(owner, br.main(), f, "F1", "10", "1");
        // G: a batch that exists but holds nothing, a true zero.
        UUID g = fx.item(owner, "Item G", "GGG");
        fx.balance(owner, br.main(), fx.batch(owner, br.main(), g, "G1", "1", null), "0");

        save(owner, a, null, level(br.main(), "10", "40", "25")).andExpect(status().isCreated()); // 4 <= 10: LOW
        save(owner, a, null, level(br.second(), "10", "40", null)).andExpect(status().isCreated()); // 100 > 10: OK
        save(owner, b, null, level(br.main(), "0.0001", null, "12")).andExpect(status().isCreated()); // 0.0001 <= 0.0001: LOW
        save(owner, c, null, level(br.main(), "3", null, null)).andExpect(status().isCreated()); // no batches: OUT, no suggestion
        save(owner, d, null, level(br.main(), "10", "60", null)).andExpect(status().isCreated()); // 50 > 10: OK
        save(owner, f, null, level(br.main(), "10", null, "5")).andExpect(status().isCreated()); // 10 <= 10: LOW (equal)
        save(owner, g, null, level(br.main(), "5", "20", "7")).andExpect(status().isCreated()); // 0 on hand: OUT, max wins: 20

        // Default view LOW = low and out, out of stock first, then by name; E (no level) never appears.
        call(get(LOW), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Item C")).andExpect(jsonPath("$.items[0].state").value("OUT"))
                .andExpect(jsonPath("$.items[0].onHandQty").value("0.0000"))
                .andExpect(jsonPath("$.items[0].minQty").value("3.0000")).andExpect(jsonPath("$.items[0].maxQty").doesNotExist())
                .andExpect(jsonPath("$.items[0].reorderQty").doesNotExist())
                .andExpect(jsonPath("$.items[0].suggestedOrderQty").doesNotExist())
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop")).andExpect(jsonPath("$.items[0].itemCode").value("CCC"))
                .andExpect(jsonPath("$.items[1].itemName").value("Item G")).andExpect(jsonPath("$.items[1].state").value("OUT"))
                .andExpect(jsonPath("$.items[1].suggestedOrderQty").value("20.0000")) // max - 0, wins over reorderQty 7
                .andExpect(jsonPath("$.items[2].itemName").value("Item A")).andExpect(jsonPath("$.items[2].state").value("LOW"))
                .andExpect(jsonPath("$.items[2].onHandQty").value("4.0000")) // summed over its two Main batches only
                .andExpect(jsonPath("$.items[2].suggestedOrderQty").value("36.0000")) // 40 - 4
                .andExpect(jsonPath("$.items[3].itemName").value("Item B")).andExpect(jsonPath("$.items[3].state").value("LOW"))
                .andExpect(jsonPath("$.items[3].suggestedOrderQty").value("12.0000")) // no max: the fixed reorder qty
                .andExpect(jsonPath("$.items[4].itemName").value("Item F")).andExpect(jsonPath("$.items[4].state").value("LOW"))
                .andExpect(jsonPath("$.items[4].suggestedOrderQty").value("5.0000"))
                .andExpect(jsonPath("$.summary.lowCount").value(3)).andExpect(jsonPath("$.summary.outCount").value(2))
                .andExpect(jsonPath("$.summary.levelsSetCount").value(7));

        call(get(LOW + "?view=OUT"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Item C")).andExpect(jsonPath("$.items[1].itemName").value("Item G"))
                .andExpect(jsonPath("$.summary.levelsSetCount").value(7)); // the summary ignores the view
        call(get(LOW + "?view=ALL"), owner).andExpect(jsonPath("$.totalItems").value(7))
                .andExpect(jsonPath("$.items[?(@.state == 'OK')].suggestedOrderQty")
                        .value(org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.nullValue()))) // healthy rows suggest nothing
                .andExpect(jsonPath("$.items[?(@.itemName == 'Item D')].state").value("OK"))
                .andExpect(jsonPath("$.items[?(@.itemName == 'Item A' && @.branchName == 'Second shop')].onHandQty").value("100.0000"));
        call(get(LOW + "?view=LOW"), owner).andExpect(jsonPath("$.totalItems").value(5));
        call(get(LOW + "?view=abc"), owner).andExpect(status().isBadRequest());

        // Filters: branch, search (a literal % is not a wildcard), and both narrow the summary too.
        call(get(LOW + "?branchId=" + br.second() + "&view=ALL"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.summary.levelsSetCount").value(1)).andExpect(jsonPath("$.summary.lowCount").value(0));
        call(get(LOW + "?q=item a"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.summary.levelsSetCount").value(2));
        call(get(LOW + "?q=GGG"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(LOW + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(LOW + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(LOW + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));

        // Paging keeps the order.
        call(get(LOW + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.items[0].itemName").value("Item A"));
        call(get(LOW + "?size=2&page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(5));
        call(get(LOW + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(LOW + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(LOW + "?page=-1"), owner).andExpect(status().isBadRequest());

        // The Inventory dashboard tile counts the same low + out rows of the whole tenant (E has no level: not counted).
        call(get("/api/v1/dashboard/inventory"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[1].key").value("LOW_STOCK")).andExpect(jsonPath("$.tiles[1].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[1].value").value("5")).andExpect(jsonPath("$.tiles[1].reason").doesNotExist())
                .andExpect(jsonPath("$.tiles[4].status").value("AVAILABLE")) // dead stock and pending GRNs are real figures now
                .andExpect(jsonPath("$.tiles[5].status").value("AVAILABLE"));

        // A change to the stock is seen at once: stock up C's neighbour F above its minimum and it leaves the list.
        fx.stocked(owner, br.main(), f, "F2", "5", "1");
        call(get(LOW), owner).andExpect(jsonPath("$.totalItems").value(4));
        // Removing a level removes the medicine from the page.
        call(delete(LEVELS + "/" + c + "?branchId=" + br.main()).header("If-Match", "\"0\""), owner)
                .andExpect(status().isNoContent());
        call(get(LOW), owner).andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void permissionsPerRole() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lowperm", "items-terms");
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        UUID item = fx.item(owner, "Item P", "PPP");
        save(owner, item, null, level(br.main(), "5", null, null)).andExpect(status().isCreated());

        // inventory.lowstock.view: OW BM IM PH. Not the billing operator or the accountant.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            String bearer = fx.staffBearer(owner, role);
            mvc.perform(get(LOW).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
            mvc.perform(get(LEVELS).header("Authorization", bearer)).andExpect(status().isOk());
        }
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = fx.staffBearer(owner, role);
            mvc.perform(get(LOW).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(LEVELS).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        // inventory.reorder.manage: OW IM only. The branch manager and pharmacist can read but not change.
        String body = level(br.main(), "6", null, null);
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            String bearer = fx.staffBearer(owner, role);
            mvc.perform(put(LEVELS + "/" + item).header("Authorization", bearer).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(delete(LEVELS + "/" + item + "?branchId=" + br.main()).header("Authorization", bearer)
                    .header("If-Match", "\"0\"")).andExpect(status().isForbidden());
        }
        String im = fx.staffBearer(owner, "INVENTORY_MANAGER");
        mvc.perform(put(LEVELS + "/" + item).header("Authorization", im).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.minQty").value("6.0000"));
        mvc.perform(get(LOW)).andExpect(status().isUnauthorized());
        mvc.perform(put(LEVELS + "/" + item).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anotherTenantsLevelsStockAndIdsAreInvisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "lowa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "lowb", "items-terms");
        LedgerFixture fx = fx();
        Branches ba = fx.branches(a);
        Branches bb = fx.branches(b);
        UUID itemA = fx.item(a, "Item A", "AAA");
        UUID itemB = fx.item(b, "Item B", "BBB");
        save(a, itemA, null, level(ba.main(), "5", null, null)).andExpect(status().isCreated());
        save(b, itemB, null, level(bb.main(), "5", null, null)).andExpect(status().isCreated());
        save(b, itemB, null, level(bb.second(), "5", null, null)).andExpect(status().isCreated());

        // Each tenant sees only its own rows and counts.
        call(get(LOW), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Item A"));
        call(get(LOW), b).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.summary.levelsSetCount").value(2));
        call(get(LEVELS), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get("/api/v1/dashboard/inventory"), a).andExpect(jsonPath("$.tiles[1].value").value("1"));
        call(get("/api/v1/dashboard/inventory"), b).andExpect(jsonPath("$.tiles[1].value").value("2"));

        // A's branch and medicine are "not found" for B, never "forbidden"; B cannot set or remove A's level.
        call(get(LOW + "?branchId=" + ba.main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(LEVELS + "?branchId=" + ba.main()), b).andExpect(status().isNotFound());
        save(b, itemA, null, level(bb.main(), "5", null, null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        save(b, itemB, null, level(ba.main(), "5", null, null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(delete(LEVELS + "/" + itemA + "?branchId=" + ba.main()).header("If-Match", "\"0\""), b)
                .andExpect(status().isNotFound());
        call(delete(LEVELS + "/" + itemB + "?branchId=" + ba.main()).header("If-Match", "\"0\""), b)
                .andExpect(status().isNotFound());
        call(get(LOW), a).andExpect(jsonPath("$.totalItems").value(1)); // A's level survived
    }
}
