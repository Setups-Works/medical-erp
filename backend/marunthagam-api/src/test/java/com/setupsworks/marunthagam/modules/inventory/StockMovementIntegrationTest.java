package com.setupsworks.marunthagam.modules.inventory;

import static com.setupsworks.marunthagam.modules.inventory.LedgerFixture.TODAY;
import static com.setupsworks.marunthagam.modules.inventory.LedgerFixture.at;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.inventory.LedgerFixture.Branches;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stock movement history (/inventory/movements, INV-02 + RPT-04) on PostgreSQL 17: the default period, India-day
 * boundaries, type and direction filters, search, branch / medicine filters, paging, whole-set summary sums, the
 * adjustment document number, validation, permissions and another tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StockMovementIntegrationTest {

    private static final String URL = "/api/v1/stock/movements";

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

    private record World(Branches br, UUID amox, UUID para) {
    }

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String day(int daysAgo) {
        return TODAY.minusDays(daysAgo).toString();
    }

    private static String range(int fromDaysAgo, int toDaysAgo) {
        return "from=" + day(fromDaysAgo) + "&to=" + day(toDaysAgo);
    }

    /**
     * Amoxicillin batch AM1 (Main) and SC1 (Second), Paracetamol batch PC1 (Main). Newest first they are:
     * m8 PC1 COUNT +1 (today 00:00:00 IST), m7 AM1 ADJUSTMENT +3 (day -1, source id with no document),
     * m6 SC1 ADJUSTMENT -1 (day -3, document ADJ/TEST/000001), m5 PC1 PURCHASE +8 (day -4 00:00:00 IST),
     * m4 PC1 SALE -2 (day -5 23:59:59 IST), m3 AM1 SALE -5 (day -10 11:00), m2 AM1 PURCHASE +20 (day -10 10:00); and
     * m1 AM1 OPENING +100 (day -40, outside the default 30 days).
     */
    private World ledger(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID amox = fx.item(who, "Amoxicillin 250", "AMX250");
        UUID para = fx.item(who, "Paracetamol 500", "PCM500");
        UUID am1 = fx.batch(who, br.main(), amox, "AM1", "2", null);
        UUID sc1 = fx.batch(who, br.second(), amox, "SC1", "2", null);
        UUID pc1 = fx.batch(who, br.main(), para, "PC1", "1", null);
        UUID adj = fx.adjustment(who, br.second(), "ADJ/TEST/000001");
        fx.movement(who, br.main(), am1, "100", at(TODAY.minusDays(40), 12, 0, 0), "OPENING", null, null);
        fx.movement(who, br.main(), am1, "20", at(TODAY.minusDays(10), 10, 0, 0), "PURCHASE", null, null);
        fx.movement(who, br.main(), am1, "-5", at(TODAY.minusDays(10), 11, 0, 0), "SALE", null, null);
        fx.movement(who, br.main(), pc1, "-2", at(TODAY.minusDays(5), 23, 59, 59), "SALE", null, null);
        fx.movement(who, br.main(), pc1, "8", at(TODAY.minusDays(4), 0, 0, 0), "PURCHASE", null, null);
        fx.movement(who, br.second(), sc1, "-1", at(TODAY.minusDays(3), 9, 0, 0), "ADJUSTMENT", "STOCK_ADJUSTMENT", adj);
        fx.movement(who, br.main(), am1, "3", at(TODAY.minusDays(1), 10, 0, 0), "ADJUSTMENT", "STOCK_ADJUSTMENT",
                UUID.randomUUID());
        fx.movement(who, br.main(), pc1, "1", at(TODAY, 0, 0, 0), "COUNT", null, null);
        return new World(br, amox, para);
    }

    @Test
    void defaultPeriodIsTheLastThirtyDaysNewestFirstWithTheWholeSetSummary() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mvdefault", "items-terms");
        World w = ledger(owner);

        call(get(URL), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value(TODAY.toString())).andExpect(jsonPath("$.from").value(day(29)))
                .andExpect(jsonPath("$.types.length()").value(14)).andExpect(jsonPath("$.types[0]").value("PURCHASE"))
                .andExpect(jsonPath("$.totalItems").value(7)).andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.items[0].movementType").value("COUNT"))
                .andExpect(jsonPath("$.items[0].qtyChange").value("1.0000"))
                .andExpect(jsonPath("$.items[0].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.items[0].itemCode").value("PCM500"))
                .andExpect(jsonPath("$.items[0].batchNo").value("PC1"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].branchId").value(w.br().main().toString()))
                .andExpect(jsonPath("$.items[0].itemId").value(w.para().toString()))
                .andExpect(jsonPath("$.items[0].sourceType").doesNotExist())
                .andExpect(jsonPath("$.items[0].sourceNo").doesNotExist())
                .andExpect(jsonPath("$.items[1].movementType").value("ADJUSTMENT"))
                .andExpect(jsonPath("$.items[1].sourceType").value("STOCK_ADJUSTMENT"))
                .andExpect(jsonPath("$.items[1].sourceNo").doesNotExist()) // a source id with no document found
                .andExpect(jsonPath("$.items[2].qtyChange").value("-1.0000"))
                .andExpect(jsonPath("$.items[2].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[2].sourceNo").value("ADJ/TEST/000001"))
                .andExpect(jsonPath("$.items[3].movementType").value("PURCHASE"))
                .andExpect(jsonPath("$.items[4].movementType").value("SALE"))
                .andExpect(jsonPath("$.items[4].qtyChange").value("-2.0000"))
                .andExpect(jsonPath("$.items[5].qtyChange").value("-5.0000")) // 11:00 before 10:00: newest first
                .andExpect(jsonPath("$.items[6].qtyChange").value("20.0000"))
                .andExpect(jsonPath("$.summary.inQty").value("32.0000")).andExpect(jsonPath("$.summary.outQty").value("8.0000"))
                .andExpect(jsonPath("$.summary.netQty").value("24.0000")).andExpect(jsonPath("$.summary.movementCount").value(7));

        // A longer period brings the opening stock of day -40 in; the same period with only "from" ends today.
        call(get(URL + "?" + range(40, 0)), owner).andExpect(jsonPath("$.totalItems").value(8))
                .andExpect(jsonPath("$.items[7].movementType").value("OPENING")).andExpect(jsonPath("$.summary.inQty").value("132.0000"))
                .andExpect(jsonPath("$.summary.netQty").value("124.0000"));
        call(get(URL + "?from=" + day(40)), owner).andExpect(jsonPath("$.to").value(TODAY.toString()))
                .andExpect(jsonPath("$.totalItems").value(8));
        // Only "to": 30 days ending there, so day -10 is the end and day -40 is out of reach (day -39 is the start).
        call(get(URL + "?to=" + day(10)), owner).andExpect(jsonPath("$.from").value(day(39))).andExpect(jsonPath("$.totalItems").value(2));
    }

    @Test
    void periodEndsAreWholeIndiaDaysBothIncluded() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mvbound", "items-terms");
        ledger(owner);

        // Day -5 holds the sale at 23:59:59 IST and not the purchase one second later (00:00:00 IST on day -4).
        call(get(URL + "?" + range(5, 5)), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].movementType").value("SALE")).andExpect(jsonPath("$.summary.outQty").value("2.0000"))
                .andExpect(jsonPath("$.summary.inQty").value("0.0000")).andExpect(jsonPath("$.summary.netQty").value("-2.0000"));
        call(get(URL + "?" + range(4, 4)), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].movementType").value("PURCHASE"));
        call(get(URL + "?" + range(5, 4)), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?" + range(0, 0)), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].movementType").value("COUNT"));
        call(get(URL + "?" + range(2, 2)), owner).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.summary.movementCount").value(0)).andExpect(jsonPath("$.summary.netQty").value("0.0000"));
    }

    @Test
    void filtersByTypeDirectionMedicineBranchAndSearch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mvfilter", "items-terms");
        World w = ledger(owner);

        call(get(URL + "?type=SALE"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.summary.outQty").value("7.0000")).andExpect(jsonPath("$.summary.inQty").value("0.0000"));
        call(get(URL + "?type=ADJUSTMENT"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.summary.netQty").value("2.0000"));
        call(get(URL + "?type=TRANSFER_IN"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?type="), owner).andExpect(jsonPath("$.totalItems").value(7)); // empty = no filter

        call(get(URL + "?direction=IN"), owner).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.summary.inQty").value("32.0000")).andExpect(jsonPath("$.summary.outQty").value("0.0000"));
        call(get(URL + "?direction=OUT"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.summary.outQty").value("8.0000")).andExpect(jsonPath("$.summary.inQty").value("0.0000"));
        call(get(URL + "?direction=ALL"), owner).andExpect(jsonPath("$.totalItems").value(7));
        call(get(URL + "?type=ADJUSTMENT&direction=OUT"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].sourceNo").value("ADJ/TEST/000001"));

        call(get(URL + "?itemId=" + w.amox()), owner).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.summary.netQty").value("17.0000"));
        call(get(URL + "?branchId=" + w.br().second()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].batchNo").value("SC1"));

        call(get(URL + "?q=amox"), owner).andExpect(jsonPath("$.totalItems").value(4)); // name
        call(get(URL + "?q=PCM5"), owner).andExpect(jsonPath("$.totalItems").value(3)); // code
        call(get(URL + "?q=sc1"), owner).andExpect(jsonPath("$.totalItems").value(1)); // batch number
        call(get(URL).queryParam("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0)); // wildcards are literal
        call(get(URL).queryParam("q", "  "), owner).andExpect(jsonPath("$.totalItems").value(7)); // blank = no search
        call(get(URL + "?q=amox&type=SALE&direction=OUT&itemId=" + w.amox() + "&branchId=" + w.br().main()), owner)
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.summary.netQty").value("-5.0000"));
    }

    @Test
    void pagesKeepTheOrderAndTheWholeSetSummary() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mvpage", "items-terms");
        ledger(owner);

        call(get(URL + "?size=2&page=0"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalItems").value(7)).andExpect(jsonPath("$.totalPages").value(4))
                .andExpect(jsonPath("$.items[0].movementType").value("COUNT"))
                .andExpect(jsonPath("$.summary.inQty").value("32.0000"));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].sourceNo").value("ADJ/TEST/000001"))
                .andExpect(jsonPath("$.items[1].movementType").value("PURCHASE")).andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.summary.movementCount").value(7));
        call(get(URL + "?size=2&page=3"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].qtyChange").value("20.0000"));
        call(get(URL + "?size=2&page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(7));
    }

    @Test
    void emptyLedgerIsGenuinelyEmpty() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mvempty", "items-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.types.length()").value(14)).andExpect(jsonPath("$.summary.inQty").value("0.0000"))
                .andExpect(jsonPath("$.summary.outQty").value("0.0000")).andExpect(jsonPath("$.summary.netQty").value("0.0000"))
                .andExpect(jsonPath("$.summary.movementCount").value(0));
    }

    @Test
    void validation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "mvbad", "items-terms");
        ledger(owner);

        call(get(URL + "?" + range(1, 2)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_DATE_RANGE_INVALID"));
        // 366 days is the longest (default meno.inventory.movement-max-range-days); 367 is too long.
        call(get(URL + "?" + range(365, 0)), owner).andExpect(status().isOk());
        call(get(URL + "?" + range(366, 0)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_DATE_RANGE_INVALID"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("366")));
        call(get(URL + "?type=sale"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_MOVEMENT_TYPE_INVALID"));
        call(get(URL + "?type=REFUND"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_MOVEMENT_TYPE_INVALID"));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(URL + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "?itemId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        for (String bad : new String[] { "from=abc", "to=2026-13-01", "from=04-12-2026", "direction=SIDEWAYS",
                "direction=in", "itemId=not-a-uuid", "branchId=not-a-uuid", "size=101", "size=0", "page=-1" }) {
            call(get(URL + "?" + bad), owner).andExpect(status().is4xxClientError());
        }
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "mva", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "mvb", "items-terms");
        World wa = ledger(a);
        LedgerFixture fx = fx();
        Branches bb = fx.branches(b);
        fx.stocked(b, bb.main(), fx.item(b, "Item B", "BBB"), "B1", "3", "5");

        // inventory.stock.view: OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST. Not the accountant or billing.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            mvc.perform(get(URL).header("Authorization", fx.staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(7));
        }
        for (String role : new String[] { "ACCOUNTANT", "BILLING_OPERATOR" }) {
            mvc.perform(get(URL).header("Authorization", fx.staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        // Tenant B sees only its own movement; A's rows, branch and medicine are not found, never forbidden.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].itemName").value("Item B"))
                .andExpect(jsonPath("$.summary.inQty").value("3.0000"))
                .andExpect(jsonPath("$.items[?(@.itemName == 'Amoxicillin 250')]").isEmpty());
        call(get(URL + "?q=amox"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?branchId=" + wa.br().main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "?itemId=" + wa.amox()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_NOT_FOUND"));
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(7));
    }
}
