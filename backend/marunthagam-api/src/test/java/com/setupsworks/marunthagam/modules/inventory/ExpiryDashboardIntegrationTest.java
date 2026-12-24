package com.setupsworks.marunthagam.modules.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * Expiry dashboard (/inventory/expiry, INV-05) on PostgreSQL 17: cumulative 30 / 60 / 90 day windows with their
 * boundaries, EXPIRED, only batches with stock, the tab summary, filters, paging, validation of the window, the
 * honestly unavailable actions, permissions and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ExpiryDashboardIntegrationTest {

    private static final String URL = "/api/v1/stock/expiry";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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
    void windowsAreCumulativeAndTheSummaryCountsEveryTab() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expwin", "items-terms");
        Branches br = stock(owner);

        // Default = the smallest window (30): 0..30 days left, earliest expiry first, only batches with stock.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.window").value("30"))
                .andExpect(jsonPath("$.windows[0]").value(30)).andExpect(jsonPath("$.windows[1]").value(60))
                .andExpect(jsonPath("$.windows[2]").value(90)).andExpect(jsonPath("$.windows.length()").value(3))
                .andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.items[0].itemName").value("Item T0"))
                .andExpect(jsonPath("$.items[0].daysToExpiry").value(0)) // today itself is not yet expired
                .andExpect(jsonPath("$.items[0].expiryDate").value(TODAY.toString()))
                .andExpect(jsonPath("$.items[0].qty").value("1.0000")).andExpect(jsonPath("$.items[0].mrp").value("20.0000"))
                .andExpect(jsonPath("$.items[0].landedCost").value("10.0000")).andExpect(jsonPath("$.items[0].value").value("10.0000"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE")).andExpect(jsonPath("$.items[0].batchNo").value("T0"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].itemId").exists()).andExpect(jsonPath("$.items[0].batchId").exists())
                .andExpect(jsonPath("$.items[1].itemName").value("Item S5"))
                .andExpect(jsonPath("$.items[1].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[2].itemName").value("Item T10"))
                .andExpect(jsonPath("$.items[3].itemName").value("Item T30")) // day 30 is inside the 30 window
                .andExpect(jsonPath("$.items[3].landedCost").doesNotExist())
                .andExpect(jsonPath("$.items[3].value").value("12.0000")) // falls back to the purchase rate 4 x 3
                .andExpect(jsonPath("$.summary.length()").value(4))
                .andExpect(jsonPath("$.summary[0].window").value("30")).andExpect(jsonPath("$.summary[0].batchCount").value(4))
                .andExpect(jsonPath("$.summary[0].qty").value("17.0000")).andExpect(jsonPath("$.summary[0].value").value("43.0000"))
                .andExpect(jsonPath("$.summary[1].window").value("60")).andExpect(jsonPath("$.summary[1].batchCount").value(6))
                .andExpect(jsonPath("$.summary[1].qty").value("26.0000")).andExpect(jsonPath("$.summary[1].value").value("57.0000"))
                .andExpect(jsonPath("$.summary[2].window").value("90")).andExpect(jsonPath("$.summary[2].batchCount").value(8))
                .andExpect(jsonPath("$.summary[2].qty").value("39.0000")).andExpect(jsonPath("$.summary[2].value").value("82.0000"))
                .andExpect(jsonPath("$.summary[3].window").value("EXPIRED")).andExpect(jsonPath("$.summary[3].batchCount").value(2))
                .andExpect(jsonPath("$.summary[3].qty").value("19.0000")).andExpect(jsonPath("$.summary[3].value").value("18.0000"));

        // 60 includes the 30 batches; 90 includes the 60 ones; day 91 and past days are never inside.
        call(get(URL + "?window=60"), owner).andExpect(jsonPath("$.window").value("60")).andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[4].itemName").value("Item T31")).andExpect(jsonPath("$.items[5].itemName").value("Item T60"));
        call(get(URL + "?window=90"), owner).andExpect(jsonPath("$.totalItems").value(8))
                .andExpect(jsonPath("$.items[7].itemName").value("Item T90"));
        call(get(URL + "?window=30"), owner).andExpect(jsonPath("$.totalItems").value(4));

        // EXPIRED: before today, earliest (oldest) first; a batch with no cost has no value.
        call(get(URL + "?window=EXPIRED"), owner).andExpect(jsonPath("$.window").value("EXPIRED"))
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].itemName").value("Item X400"))
                .andExpect(jsonPath("$.items[0].daysToExpiry").value(-400)).andExpect(jsonPath("$.items[0].value").doesNotExist())
                .andExpect(jsonPath("$.items[0].landedCost").doesNotExist())
                .andExpect(jsonPath("$.items[1].itemName").value("Item X1")).andExpect(jsonPath("$.items[1].daysToExpiry").value(-1))
                .andExpect(jsonPath("$.items[1].value").value("18.0000")).andExpect(jsonPath("$.summary.length()").value(4));

        // One branch: the rows and the summary both narrow; the summary ignores the window but follows the filters.
        call(get(URL + "?branchId=" + br.main()), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.summary[0].batchCount").value(3)).andExpect(jsonPath("$.summary[0].qty").value("6.0000"))
                .andExpect(jsonPath("$.summary[0].value").value("32.0000")).andExpect(jsonPath("$.summary[3].batchCount").value(1));
        call(get(URL + "?branchId=" + br.second() + "&window=EXPIRED"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Item X400"));

        // Search by medicine name or batch number (2+ characters); a literal % is not a wildcard.
        call(get(URL + "?window=90&q=item t6"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?window=90&q=T90"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=t"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVENTORY_SEARCH_TOO_SHORT"));

        // Paging keeps the order and the summary.
        call(get(URL + "?window=90&size=3&page=2"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.items[0].itemName").value("Item T61"))
                .andExpect(jsonPath("$.summary[2].batchCount").value(8));
        call(get(URL + "?size=1&page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(4));
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());

        // The window is validated against the configured list: anything else is a 400 with its own code.
        for (String bad : new String[] { "45", "0", "abc", "-30", "030", "expired", "3.0", "91" }) {
            call(get(URL + "?window=" + bad), owner).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVENTORY_EXPIRY_WINDOW_INVALID"));
        }
        call(get(URL + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
    }

    @Test
    void theActionsPointToTheirPages() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expact", "items-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.summary[0].batchCount").value(0)).andExpect(jsonPath("$.summary[0].value").value("0.0000"))
                .andExpect(jsonPath("$.actions.length()").value(3))
                .andExpect(jsonPath("$.actions[0].key").value("RETURN_TO_SUPPLIER"))
                .andExpect(jsonPath("$.actions[1].key").value("DISCOUNT"))
                .andExpect(jsonPath("$.actions[2].key").value("TRANSFER"))
                .andExpect(jsonPath("$.actions[0].available").value(true))
                .andExpect(jsonPath("$.actions[1].available").value(true))
                .andExpect(jsonPath("$.actions[2].available").value(true))
                .andExpect(jsonPath("$.actions[0].reason").isNotEmpty()).andExpect(jsonPath("$.actions[2].reason").isNotEmpty());
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "expa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "expb", "items-terms");
        Branches ba = stock(a);
        stock(b);

        // inventory.stock.view: OW BM IM PH. Not the billing operator.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(4));
        }
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "BILLING_OPERATOR"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        // Tenant B reads only its own stock, and A's branch is 404, not 403.
        call(get(URL + "?window=90"), b).andExpect(jsonPath("$.totalItems").value(8))
                .andExpect(jsonPath("$.items[?(@.branchId == '" + ba.main() + "')]").isEmpty());
        call(get(URL + "?branchId=" + ba.main()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_BRANCH_NOT_FOUND"));
        // Delete everything of A: B's numbers do not move.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("update stock_balance set qty = 0"));
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.summary[0].batchCount").value(4));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    /**
     * Batches by days left (qty x cost): T0 (1 x 10), T10 (2 x 5), T30 (3 x purchase 4), T31 (4 x 1), T60 (5 x 2),
     * T61 (6 x 3), T90 (7 x 1), T91 (8 x 1) in the main shop; S5 (11 x 1) in the second shop; expired X1 (9 x 2) and
     * X400 (10, no cost, second shop); Z5 expiring in 5 days with nothing on hand.
     */
    private Branches stock(SignedUp who) {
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
        batch(who, br.main(), "T0", 0, "1", "10", null);
        batch(who, br.main(), "T10", 10, "2", "5", null);
        batch(who, br.main(), "T30", 30, "3", null, "4");
        batch(who, br.main(), "T31", 31, "4", "1", null);
        batch(who, br.main(), "T60", 60, "5", "2", null);
        batch(who, br.main(), "T61", 61, "6", "3", null);
        batch(who, br.main(), "T90", 90, "7", "1", null);
        batch(who, br.main(), "T91", 91, "8", "1", null);
        batch(who, br.second(), "S5", 5, "11", "1", null);
        batch(who, br.main(), "X1", -1, "9", "2", null);
        batch(who, br.second(), "X400", -400, "10", null, null);
        batch(who, br.main(), "Z5", 5, "0", "1", null);
        return br;
    }

    private void batch(SignedUp who, UUID branch, String no, int daysLeft, String qty, String landed, String purchase) {
        UUID item = Uuids.v7();
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into item (id, tenant_id, code, name, is_active, created_at, updated_at)
                    values (?, ?, null, ?, true, now(), now())""", item, who.tenantId(), "Item " + no);
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost,
                                       purchase_rate, status, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, 20, ?::numeric, ?::numeric, 'ACTIVE', now(), now())""", id, who.tenantId(),
                    branch, item, no, TODAY.plusDays(daysLeft), landed, purchase);
            jdbc.update("""
                    insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                    values (?, ?, ?, ?::numeric, now(), now())""", id, who.tenantId(), branch, qty);
            return null;
        });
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
