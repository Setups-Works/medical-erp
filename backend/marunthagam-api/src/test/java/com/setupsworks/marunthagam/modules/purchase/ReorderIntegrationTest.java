package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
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
 * Reorder management (/inventory/reorder) on PostgreSQL 17: suggestions from levels, stock, open orders and recent
 * sales (CALCULATIONS.md section 17), the short book, permissions and tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ReorderIntegrationTest {

    private static final String SUGGESTIONS = "/api/v1/reorder/suggestions";
    private static final String BOOK = "/api/v1/short-book";

    private record Shop(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void suggestsFromLevelsStockAndSalesAndKeepsAShortBook() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "reorda", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "reordb", "items-terms");
        Shop shop = shop(a);
        shop(b);
        UUID low = item(a, "LOW1", "Low Level Tablet");
        UUID fine = item(a, "FINE1", "Plenty Tablet");
        UUID fast = item(a, "FAST1", "Fast Seller Tablet");
        level(a, shop, low, "10", "50");
        level(a, shop, fine, "10", "50");
        stock(a, shop, low, "4");
        stock(a, shop, fine, "40");
        sale(a, shop, fast, "60"); // 60 in 30 days = 2 a day; lead 7 days: point 14, max 2 x 22 = 44

        String body = call(get(SUGGESTIONS), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.velocityDays").value(30)).andExpect(jsonPath("$.leadTimeDays").value(7))
                .andExpect(jsonPath("$.rows.length()").value(2)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(body, "$.rows[?(@.itemCode == 'LOW1')].suggestedQty"))
                .containsExactly("46");
        assertThat(JsonPath.<java.util.List<String>>read(body, "$.rows[?(@.itemCode == 'FAST1')].suggestedQty"))
                .containsExactly("44");
        assertThat(JsonPath.<java.util.List<String>>read(body, "$.rows[?(@.itemCode == 'FAST1')].computedMin"))
                .containsExactly("14");

        // The short book pulls a healthy medicine into the list, with the asked quantity.
        String added = call(post(BOOK), a.bearer(), json(fine, ",\"qty\":\"5\",\"note\":\"Asked twice\""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String entry = JsonPath.read(added, "$.id");
        call(post(BOOK), a.bearer(), json(fine, "")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PURCHASE_SHORTBOOK_EXISTS"));
        call(post(BOOK), a.bearer(), json(low, ",\"qty\":\"0\"")).andExpect(status().isBadRequest());
        call(get(SUGGESTIONS), a.bearer(), null).andExpect(jsonPath("$.rows.length()").value(3))
                .andExpect(jsonPath("$.rows[0].itemCode").value("FINE1"))
                .andExpect(jsonPath("$.rows[0].reasons[0]").value("SHORT_BOOK"));

        // Another business sees nothing of it and cannot close it or use A's medicine or branch.
        call(get(SUGGESTIONS), b.bearer(), null).andExpect(jsonPath("$.rows").isEmpty());
        call(get(BOOK), b.bearer(), null).andExpect(jsonPath("$.items").isEmpty());
        call(get(SUGGESTIONS + "?branchId=" + shop.branch()), b.bearer(), null).andExpect(status().isBadRequest());
        call(post(BOOK), b.bearer(), json(fine, "")).andExpect(status().isBadRequest());
        String close = BOOK + "/" + entry + "/close";
        String closed = "{\"outcome\":\"CLOSED\"}";
        call(post(close).header("If-Match", "\"0\""), b.bearer(), closed).andExpect(status().isNotFound());

        String billing = staffBearer(a, "BILLING_OPERATOR");
        call(get(SUGGESTIONS), billing, null).andExpect(status().isForbidden());
        call(post(BOOK), billing, json(low, "")).andExpect(status().isForbidden());

        call(post(close).header("If-Match", "\"0\""), a.bearer(), closed).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        call(post(close).header("If-Match", "\"0\""), a.bearer(), closed).andExpect(status().isConflict());
        call(get(SUGGESTIONS), a.bearer(), null).andExpect(jsonPath("$.rows.length()").value(2));
    }

    private static String json(UUID item, String rest) {
        return "{\"itemId\":\"" + item + "\"" + rest + "}";
    }

    private Shop shop(SignedUp who) {
        Shop s = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7());
        sql(who, """
                insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                     state_code, created_at, updated_at)
                values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33',
                        now(), now())""", s.company(), who.tenantId());
        sql(who, """
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                s.branch(), who.tenantId(), s.company());
        sql(who, """
                insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                            created_at, updated_at)
                values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                s.fy(), who.tenantId(), s.company());
        return s;
    }

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        sql(who, "insert into item (id, tenant_id, code, name, created_at, updated_at) values (?, ?, ?, ?, now(), now())",
                id, who.tenantId(), code, name);
        return id;
    }

    private void level(SignedUp who, Shop shop, UUID item, String min, String max) {
        sql(who, """
                insert into item_branch_setting (id, tenant_id, branch_id, item_id, min_qty, max_qty, created_at,
                                                 updated_at)
                values (?, ?, ?, ?, ?::numeric, ?::numeric, now(), now())""", Uuids.v7(), who.tenantId(), shop.branch(),
                item, min, max);
    }

    private void stock(SignedUp who, Shop shop, UUID item, String qty) {
        UUID batch = Uuids.v7();
        sql(who, """
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at, updated_at)
                values (?, ?, ?, ?, 'B1', '2099-12-31', 10, now(), now())""", batch, who.tenantId(), shop.branch(), item);
        sql(who, """
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                values (?, ?, ?, ?::numeric, now(), now())""", batch, who.tenantId(), shop.branch(), qty);
    }

    private void sale(SignedUp who, Shop shop, UUID item, String qty) {
        UUID invoice = Uuids.v7();
        sql(who, """
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    customer_name, status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'INV-1', ?, 'RETAIL', 'Walk in', 'POSTED', 100, now(), now(), now())""", invoice,
                who.tenantId(), shop.branch(), shop.company(), shop.fy(),
                Date.valueOf(LocalDate.now(ZoneId.of("Asia/Kolkata"))));
        sql(who, """
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate,
                    gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, 1, ?, 'Fast Seller Tablet', ?::numeric, 1, 5, 100, 100, now(), now())""", Uuids.v7(),
                who.tenantId(), shop.branch(), invoice, item, qty);
    }

    private void sql(SignedUp who, String statement, Object... args) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(statement, args));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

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
}
