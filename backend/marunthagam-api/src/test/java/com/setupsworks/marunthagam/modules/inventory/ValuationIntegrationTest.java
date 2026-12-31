package com.setupsworks.marunthagam.modules.inventory;

import static com.setupsworks.marunthagam.modules.inventory.LedgerFixture.TODAY;
import static com.setupsworks.marunthagam.modules.inventory.LedgerFixture.at;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Stock valuation (/inventory/valuation, INV-10) on PostgreSQL 17: the ledger replayed as on a date (movements before,
 * on and after it, the India-midnight boundary, batches created later, zero sums), batch-cost values with the purchase
 * rate fallback and flagged missing costs, grouping, filters, paging, validation, permissions and another tenant.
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
class ValuationIntegrationTest {

    private static final String URL = "/api/v1/stock/valuation";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    com.setupsworks.marunthagam.modules.accounting.repository.StockValueRepository accounts;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    private LedgerFixture fx() {
        return new LedgerFixture(mvc, jdbc, users, passwordEncoder);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private static String on(int daysAgo) {
        return "asOn=" + TODAY.minusDays(daysAgo);
    }

    /**
     * Item X: batch X1 (Main, landed 2) +10 on day -10, -3 on day -5, +4 at 23:59:59 IST on day -3, +2 at 00:00:00 IST
     * on day -2 (the very next second); batch X2 (Second shop, no landed cost, purchase rate 4) +8 on day -2. Item Y:
     * batch Y1 (Main, no cost at all) +6 on day -4. Item W: batch W1 (Main, landed 1) +5 on day -6 and -5 on day -5
     * (sums to zero). Item Z: batch Z1 (Main, landed 1) +100 today. Balances are deliberately wrong (999): the report
     * must replay the ledger, not read the cached balance.
     */
    private Branches ledger(SignedUp who) {
        LedgerFixture fx = fx();
        Branches br = fx.branches(who);
        UUID x = fx.item(who, "Item X", "XXX");
        UUID y = fx.item(who, "Item Y", "YYY");
        UUID w = fx.item(who, "Item W", "WWW");
        UUID z = fx.item(who, "Item Z", "ZZZ");
        UUID x1 = fx.batch(who, br.main(), x, "X1", "2", null);
        UUID x2 = fx.batch(who, br.second(), x, "X2", null, "4");
        UUID y1 = fx.batch(who, br.main(), y, "Y1", null, null);
        UUID w1 = fx.batch(who, br.main(), w, "W1", "1", null);
        UUID z1 = fx.batch(who, br.main(), z, "Z1", "1", null);
        fx.movement(who, br.main(), x1, "10", at(TODAY.minusDays(10), 11, 0, 0));
        fx.movement(who, br.main(), x1, "-3", at(TODAY.minusDays(5), 11, 0, 0));
        fx.movement(who, br.main(), x1, "4", at(TODAY.minusDays(3), 23, 59, 59));
        fx.movement(who, br.main(), x1, "2", at(TODAY.minusDays(2), 0, 0, 0));
        fx.movement(who, br.second(), x2, "8", at(TODAY.minusDays(2), 11, 0, 0));
        fx.movement(who, br.main(), y1, "6", at(TODAY.minusDays(4), 11, 0, 0));
        fx.movement(who, br.main(), w1, "5", at(TODAY.minusDays(6), 11, 0, 0));
        fx.movement(who, br.main(), w1, "-5", at(TODAY.minusDays(5), 11, 0, 0));
        fx.movement(who, br.main(), z1, "100", Instant.now());
        for (UUID batch : new UUID[] { x1, y1 }) {
            fx.balance(who, br.main(), batch, "999");
        }
        return br;
    }

    @Test
    void replaysTheLedgerAsOnEachDate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "valdate", "items-terms");
        Branches br = ledger(owner);

        // Day -6: X1 holds 10 (value 20) and W1 holds 5 (value 5); nothing else exists yet.
        call(get(URL + "?" + on(6)), owner).andExpect(status().isOk()).andExpect(jsonPath("$.asOn").value(TODAY.minusDays(6).toString()))
                .andExpect(jsonPath("$.method").value("BATCH_COST")).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.groups[0].label").value("Main shop")).andExpect(jsonPath("$.groups[0].key").value(br.main().toString()))
                .andExpect(jsonPath("$.groups[0].qty").value("15.0000")).andExpect(jsonPath("$.groups[0].value").value("25.0000"))
                .andExpect(jsonPath("$.groups[0].batchCount").value(2)).andExpect(jsonPath("$.groups[0].missingCostBatches").value(0))
                .andExpect(jsonPath("$.totals.qty").value("15.0000")).andExpect(jsonPath("$.totals.value").value("25.0000"))
                .andExpect(jsonPath("$.totals.missingCostBatches").value(0));
        // Day -5: X1 is 7 (14); W1 sums to zero and is left out.
        call(get(URL + "?" + on(5)), owner).andExpect(jsonPath("$.groups[0].qty").value("7.0000"))
                .andExpect(jsonPath("$.groups[0].value").value("14.0000")).andExpect(jsonPath("$.groups[0].batchCount").value(1));
        // Day -4: Y1 appears with no cost: valued 0 and flagged, so the total is marked incomplete.
        call(get(URL + "?" + on(4)), owner).andExpect(jsonPath("$.groups[0].qty").value("13.0000"))
                .andExpect(jsonPath("$.groups[0].value").value("14.0000")).andExpect(jsonPath("$.groups[0].batchCount").value(2))
                .andExpect(jsonPath("$.groups[0].missingCostBatches").value(1)).andExpect(jsonPath("$.totals.missingCostBatches").value(1));
        // Day -3: the movement at 23:59:59 IST counts (+4); the one at 00:00:00 IST the next day does not (+2).
        call(get(URL + "?" + on(3)), owner).andExpect(jsonPath("$.groups[0].qty").value("17.0000"))
                .andExpect(jsonPath("$.groups[0].value").value("22.0000"));
        // Day -2: that +2 counts now; X2 is created, in the second shop, valued at its purchase rate (8 x 4).
        call(get(URL + "?" + on(2)), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.groups[0].label").value("Main shop")).andExpect(jsonPath("$.groups[0].qty").value("19.0000"))
                .andExpect(jsonPath("$.groups[0].value").value("26.0000"))
                .andExpect(jsonPath("$.groups[1].label").value("Second shop")).andExpect(jsonPath("$.groups[1].qty").value("8.0000"))
                .andExpect(jsonPath("$.groups[1].value").value("32.0000")).andExpect(jsonPath("$.groups[1].missingCostBatches").value(0))
                .andExpect(jsonPath("$.totals.qty").value("27.0000")).andExpect(jsonPath("$.totals.value").value("58.0000"))
                .andExpect(jsonPath("$.totals.batchCount").value(3)).andExpect(jsonPath("$.totals.missingCostBatches").value(1));
        // Yesterday: the batch that is only stocked today is ignored, so it equals day -2.
        call(get(URL + "?" + on(1)), owner).andExpect(jsonPath("$.totals.qty").value("27.0000"))
                .andExpect(jsonPath("$.totals.value").value("58.0000"));
        // Default and explicit today: Z1 (100 x 1) is in; the wrong cached balances (999) are never read.
        call(get(URL), owner).andExpect(jsonPath("$.asOn").value(TODAY.toString())).andExpect(jsonPath("$.totals.qty").value("127.0000"))
                .andExpect(jsonPath("$.totals.value").value("158.0000")).andExpect(jsonPath("$.groups[0].qty").value("119.0000"));
        call(get(URL + "?" + on(0)), owner).andExpect(jsonPath("$.totals.value").value("158.0000"));
        // Before anything existed: genuinely empty, zeros.
        call(get(URL + "?" + on(400)), owner).andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.totals.qty").value("0.0000")).andExpect(jsonPath("$.totals.value").value("0.0000"));
    }

    @Test
    void groupsByMedicineFiltersAndPages() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "valgroup", "items-terms");
        Branches br = ledger(owner);

        // By medicine on day -2: X sums X1 (13 x 2) + X2 (8 x 4); Y has no cost; W is zero and absent.
        call(get(URL + "?groupBy=MEDICINE&" + on(2)), owner).andExpect(status().isOk()).andExpect(jsonPath("$.groupBy").value("MEDICINE"))
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.groups[0].label").value("Item X"))
                .andExpect(jsonPath("$.groups[0].qty").value("21.0000")).andExpect(jsonPath("$.groups[0].value").value("58.0000"))
                .andExpect(jsonPath("$.groups[0].batchCount").value(2)).andExpect(jsonPath("$.groups[0].missingCostBatches").value(0))
                .andExpect(jsonPath("$.groups[1].label").value("Item Y")).andExpect(jsonPath("$.groups[1].qty").value("6.0000"))
                .andExpect(jsonPath("$.groups[1].value").value("0.0000")).andExpect(jsonPath("$.groups[1].missingCostBatches").value(1))
                .andExpect(jsonPath("$.totals.qty").value("27.0000")).andExpect(jsonPath("$.totals.value").value("58.0000"));
        call(get(URL + "?groupBy=BRANCH&" + on(2)), owner).andExpect(jsonPath("$.groupBy").value("BRANCH"));

        // Branch filter and search narrow the totals too.
        call(get(URL + "?branchId=" + br.second() + "&" + on(2)), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.totals.value").value("32.0000"));
        call(get(URL + "?groupBy=MEDICINE&q=item x&" + on(2)), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.totals.qty").value("21.0000"));
        call(get(URL + "?groupBy=MEDICINE&q=YYY&" + on(2)), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.totals.missingCostBatches").value(1));
        call(get(URL + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Paging keeps the order and the whole-set totals.
        call(get(URL + "?groupBy=MEDICINE&size=1&page=1&" + on(2)), owner).andExpect(jsonPath("$.groups.length()").value(1))
                .andExpect(jsonPath("$.groups[0].label").value("Item Y")).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.totals.value").value("58.0000")).andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1));
        call(get(URL + "?size=1&page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(2)); // both shops hold stock today
    }

    @Test
    void validation() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "valbad", "items-terms");
        ledger(owner);
        call(get(URL + "?asOn=" + TODAY.plusDays(1)), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_AS_ON_DATE_INVALID"));
        for (String bad : new String[] { "abc", "2026-13-01", "04-12-2026", "2026-12-4" }) {
            call(get(URL + "?asOn=" + bad), owner).andExpect(status().is4xxClientError());
        }
        call(get(URL + "?groupBy=ITEM"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));
        call(get(URL + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "vala", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "valb", "items-terms");
        Branches ba = ledger(a);
        LedgerFixture fx = fx();
        Branches bb = fx.branches(b);
        fx.stocked(b, bb.main(), fx.item(b, "Item B", "BBB"), "B1", "3", "5");

        // inventory.valuation.view: OW AC IM. Not the branch manager, pharmacist or billing operator.
        for (String role : new String[] { "ACCOUNTANT", "INVENTORY_MANAGER" }) {
            mvc.perform(get(URL).header("Authorization", fx.staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totals.qty").value("127.0000"));
        }
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            mvc.perform(get(URL).header("Authorization", fx.staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        // B sees only its own stock; A's branch is 404, never 403.
        call(get(URL), b).andExpect(jsonPath("$.totals.qty").value("3.0000")).andExpect(jsonPath("$.totals.value").value("15.0000"))
                .andExpect(jsonPath("$.groups[?(@.key == '" + ba.main() + "')]").isEmpty());
        call(get(URL + "?branchId=" + ba.main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        call(get(URL + "?groupBy=MEDICINE&q=item x"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL), a).andExpect(jsonPath("$.totals.qty").value("127.0000"));
    }

    /**
     * Every case of contracts/test-vectors/inventory/valuation.json on the real ledger: one medicine per case, a batch per
     * purchase. A move between two stores of the branch changes nothing. The accounts read the same value.
     */
    @Test
    void theDatabaseValuesStockByTheChosenMethodLikeTheTestVectors() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "valmethod", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "valmethod-b", "items-terms");
        LedgerFixture fx = fx();
        Branches br = fx.branches(owner);
        JsonNode cases = JsonMapper.builder().build().readTree(Files.readString(Path.of("../../contracts/test-vectors/inventory/valuation.json")));
        int n = 0;
        for (JsonNode c : cases) {
            if (!"FIFO".equals(c.path("input").path("method").asString())) {
                continue; // the same movements appear once per method
            }
            String name = "Case " + (char) ('A' + n);
            UUID item = fx.item(owner, name, "CASE" + n);
            UUID batch = null;
            int i = 0;
            for (JsonNode m : c.path("input").path("movements")) {
                boolean comesIn = m.has("cost");
                if (comesIn) {
                    batch = fx.batch(owner, br.main(), item, name + i, m.path("cost").asString(), null);
                }
                String qty = m.path("qty").asString();
                fx.movement(owner, br.main(), batch, qty, at(TODAY.minusDays(20), 10, i++, 0),
                        comesIn ? "PURCHASE" : qty.startsWith("-") ? "SALE" : "SALES_RETURN", null, null);
            }
            UUID move = UUID.randomUUID();
            fx.movement(owner, br.main(), batch, "-1", at(TODAY.minusDays(19), 10, 0, 0), "TRANSFER_OUT", "LOCATION_MOVE", move);
            fx.movement(owner, br.main(), batch, "1", at(TODAY.minusDays(19), 10, 0, 0), "TRANSFER_IN", "LOCATION_MOVE", move);
            n++;
        }
        for (String method : new String[] { "FIFO", "WEIGHTED_AVERAGE" }) {
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                    insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'stock.valuation_method', ?, now())
                    on conflict (tenant_id, key) do update set value = excluded.value""", owner.tenantId(), method));
            String page = call(get(URL + "?groupBy=MEDICINE"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.method").value(method))
                    .andReturn().getResponse().getContentAsString();
            BigDecimal total = BigDecimal.ZERO;
            int k = 0;
            for (JsonNode c : cases) {
                if (!method.equals(c.path("input").path("method").asString())) {
                    continue;
                }
                List<String> value = JsonPath.read(page, "$.groups[?(@.label == 'Case " + (char) ('A' + k++) + "')].value");
                BigDecimal expected = new BigDecimal(c.path("expected").path("value").asString());
                // A FIFO value is spread over the batches, each rounded to 4 decimals.
                assertThat(value.stream().map(BigDecimal::new).reduce(BigDecimal.ZERO, BigDecimal::add)).as(c.path("name").asString())
                        .isCloseTo(expected, within(new BigDecimal("0.0005")));
                total = total.add(expected);
            }
            BigDecimal books = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> accounts.valueBefore(owner.tenantId(), Instant.now()));
            assertThat(books).isCloseTo(total, within(new BigDecimal("0.005")));
        }
        // Another business keeps the default.
        call(get(URL), other).andExpect(jsonPath("$.method").value("BATCH_COST")).andExpect(jsonPath("$.totals.value").value("0.0000"));
    }
}
