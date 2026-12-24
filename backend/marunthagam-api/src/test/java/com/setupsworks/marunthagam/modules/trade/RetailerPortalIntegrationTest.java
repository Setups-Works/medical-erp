package com.setupsworks.marunthagam.modules.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/**
 * WHS-10 end to end: a one-time link, the password, ordering at the customer's own rate, the order in the distributor's
 * inbox and its answer, lockout, and that a portal session reaches one customer of one business and nothing else.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=portal-terms", "meno.security.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class RetailerPortalIntegrationTest {

    private static final String STAFF = "/api/v1/portal-accesses";
    private static final String PORTAL = "/api/v1/public/portal";
    private static final String PASSWORD = "sample shop 24";
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    EmailSender email;

    private SignedUp dist;
    private UUID branch;
    private UUID customer;
    private UUID item;

    @BeforeEach
    void aDistributor() throws Exception {
        dist = CrossTenantSupport.signUp(mvc, "portal-dist", "portal-terms");
        branch = books(dist);
        customer = party(dist, "Corner Medicals");
        item = Uuids.v7();
        UUID list = Uuids.v7();
        UUID group = Uuids.v7();
        UUID batch = Uuids.v7();
        run(dist, () -> {
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Amoxicillin 500', true, now(), now())", item, dist.tenantId());
            jdbc.update("insert into price_list (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Retail', true, now(), now())", list, dist.tenantId());
            jdbc.update("insert into price_list_item (price_list_id, tenant_id, item_id, rate, created_at, updated_at) values (?, ?, ?, 80, now(), now())", list, dist.tenantId(), item);
            jdbc.update("insert into party_group (id, tenant_id, name, price_list_id, created_at, updated_at) values (?, ?, 'Shops', ?, now(), now())", group, dist.tenantId(), list);
            jdbc.update("update party set party_group_id = ? where id = ?", group, customer);
            jdbc.update("""
                    insert into free_qty_scheme (id, tenant_id, item_id, applies_to, buy_qty, free_qty, valid_from, active, created_at, updated_at)
                    values (?, ?, ?, 'SALE', 10, 1, current_date - 5, true, now(), now())""", Uuids.v7(), dist.tenantId(), item);
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 400, 100, 60, 'ACTIVE', now(), now())", batch, dist.tenantId(), branch, item);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 40, now(), now())", batch, dist.tenantId(), branch);
        });
    }

    @Test
    void aRetailerOrdersAndSeesTheAnswer() throws Exception {
        Cookie me = activate(give(customer));
        mvc.perform(get(PORTAL + "/me").cookie(me)).andExpect(status().isOk()).andExpect(jsonPath("$.shopName").value("Corner Medicals"));
        String items = text(mvc.perform(get(PORTAL + "/items?q=amox").cookie(me)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].rate").value("80.0000")).andExpect(jsonPath("$.items[0].stockQty").value("40"))
                .andExpect(jsonPath("$.items[0].freeScheme").value("10 + 1 free")));
        assertThat(items).doesNotContain("landed", "mrp", "cost");

        String key = UUID.randomUUID().toString();
        String body = order("20", quoteRef(me, "20"));
        String id = JsonPath.read(text(place(me, key, body).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.total").value("1600.0000")).andExpect(jsonPath("$.lines[0].freeQty").value("2"))
                .andExpect(jsonPath("$.canWithdraw").value(true))), "$.id");
        place(me, key, body).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        assertThat(count("select count(*) from sales_order where source = 'PORTAL' and created_by is null")).isEqualTo(1);
        staff(get("/api/v1/sales-orders?incoming=true")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));

        staff(post("/api/v1/sales-orders/" + id + "/confirm").header("If-Match", "\"0\"")).andExpect(status().isOk());
        mvc.perform(get(PORTAL + "/orders").cookie(me)).andExpect(jsonPath("$.items[0].status").value("CONFIRMED")).andExpect(jsonPath("$.items[0].canWithdraw").value(false));
        withdraw(me, id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PORTAL_ORDER_ANSWERED"));
        mvc.perform(get(PORTAL + "/outstanding").cookie(me)).andExpect(status().isOk()).andExpect(jsonPath("$.outstanding").value("0.0000"))
                .andExpect(jsonPath("$.bills").isEmpty());
    }

    @Test
    void aChangedPriceOrdersNothingAndAnUnansweredOrderIsWithdrawn() throws Exception {
        Cookie me = activate(give(customer));
        String ref = quoteRef(me, "5");
        run(dist, () -> jdbc.update("update price_list_item set rate = 81"));
        place(me, UUID.randomUUID().toString(), order("5", ref)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRADE_RATE_CHANGED"));
        assertThat(count("select count(*) from sales_order")).isZero();
        String id = JsonPath.read(text(place(me, UUID.randomUUID().toString(), order("5", quoteRef(me, "5"))).andExpect(status().isCreated())), "$.id");
        withdraw(me, id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.reason").value("Ordered twice"));
        mvc.perform(post(PORTAL + "/quote").cookie(me).contentType(JSON).content("{" + lines("0") + "}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TRADE_QTY_INVALID"));
    }

    @Test
    void aLinkWorksOnceANewOneSignsOutEverywhereAndWrongPasswordsLock() throws Exception {
        String given = give(customer);
        String token = token(given);
        String code = JsonPath.read(given, "$.shopCode");
        String id = JsonPath.read(given, "$.id");
        signIn(code, PASSWORD).andExpect(status().isUnauthorized());
        mvc.perform(post(PORTAL + "/links/" + token).contentType(JSON).content("{\"password\":\"short\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PORTAL_PASSWORD_LENGTH"));
        Cookie first = activate(given);
        mvc.perform(get(PORTAL + "/links/" + token)).andExpect(status().isNotFound());

        assertThat(count("select count(*) from portal_access where password_hash like '%" + PASSWORD + "%' or link_hash = '" + token + "'")).isZero();
        String renewed = text(staff(post(STAFF + "/" + id + "/link").header("If-Match", "\"1\"")).andExpect(status().isOk()));
        mvc.perform(get(PORTAL + "/me").cookie(first)).andExpect(status().isOk());
        Cookie second = activate(renewed);
        mvc.perform(get(PORTAL + "/me").cookie(first)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("PORTAL_SIGN_IN_REQUIRED"));

        // Typed as people type it.
        signIn(code.toLowerCase().replace("-", " "), PASSWORD).andExpect(status().isOk());
        for (int i = 0; i < 5; i++) {
            signIn(code, "not the password").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("PORTAL_SIGN_IN_WRONG"));
        }
        signIn(code, PASSWORD).andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("PORTAL_LOCKED"));
        mvc.perform(post(PORTAL + "/sign-out").cookie(second)).andExpect(status().isNoContent());
        mvc.perform(get(PORTAL + "/me").cookie(second)).andExpect(status().isUnauthorized());
    }

    @Test
    void endingAccessOrTheCustomerStopsThePortalAtOnce() throws Exception {
        String given = give(customer);
        Cookie me = activate(given);
        String id = JsonPath.read(given, "$.id");
        staff(post(STAFF).contentType(JSON).content(access(customer))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PORTAL_CUSTOMER_HAS_ACCESS"));
        staff(put(STAFF + "/" + id + "/stock-view").contentType(JSON).header("If-Match", "\"1\"").content("{\"showStockQty\":false}")).andExpect(status().isOk());
        mvc.perform(get(PORTAL + "/items?q=amox").cookie(me)).andExpect(jsonPath("$.items[0].stockQty").doesNotExist()).andExpect(jsonPath("$.items[0].inStock").value(true));
        run(dist, () -> jdbc.update("update party set is_active = false where id = ?", customer));
        mvc.perform(get(PORTAL + "/me").cookie(me)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PORTAL_CLOSED"));
        run(dist, () -> jdbc.update("update party set is_active = true where id = ?", customer));
        staff(post(STAFF + "/" + id + "/end").header("If-Match", "\"2\"")).andExpect(status().isNoContent());
        mvc.perform(get(PORTAL + "/me").cookie(me)).andExpect(status().isUnauthorized());
        signIn(JsonPath.read(given, "$.shopCode"), PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void aSessionReachesOneCustomerOfOneBusiness() throws Exception {
        Cookie me = activate(give(customer));
        String key = UUID.randomUUID().toString();
        String id = JsonPath.read(text(place(me, key, order("5", quoteRef(me, "5"))).andExpect(status().isCreated())), "$.id");

        // Another customer of the same distributor, with the same key.
        Cookie neighbour = activate(give(party(dist, "Next Door Medicals")));
        mvc.perform(get(PORTAL + "/orders").cookie(neighbour)).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(PORTAL + "/orders/" + id).cookie(neighbour)).andExpect(status().isNotFound());
        withdraw(neighbour, id).andExpect(status().isNotFound());
        mvc.perform(get(PORTAL + "/items?q=amox").cookie(neighbour)).andExpect(jsonPath("$.items[0].rate").doesNotExist());
        place(neighbour, key, order("5", "x")).andExpect(status().isConflict());

        // Another business.
        SignedUp other = CrossTenantSupport.signUp(mvc, "portal-other", "portal-terms");
        String access = as(dist, () -> jdbc.queryForObject("select id::text from portal_access where customer_id = ?", String.class, customer));
        mvc.perform(get(STAFF).header("Authorization", other.bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(post(STAFF + "/" + access + "/link").header("Authorization", other.bearer()).header("If-Match", "\"1\"")).andExpect(status().isNotFound());
        mvc.perform(post(STAFF + "/" + access + "/end").header("Authorization", other.bearer()).header("If-Match", "\"1\"")).andExpect(status().isNotFound());
        mvc.perform(post(STAFF).header("Authorization", other.bearer()).contentType(JSON).content(access(customer))).andExpect(status().isNotFound());
        assertThat(TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.queryForObject("select count(*) from portal_access", Integer.class))).isZero();
        assertThat(TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.queryForObject("select count(*) from portal_session", Integer.class))).isZero();

        // The portal's cookie is no Marunthagam sign-in, and a Marunthagam sign-in is no portal session.
        mvc.perform(get("/api/v1/sales-orders").cookie(me)).andExpect(status().isUnauthorized());
        mvc.perform(get(STAFF).cookie(me)).andExpect(status().isUnauthorized());
        staff(get(PORTAL + "/orders")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private String access(UUID customerId) {
        return "{\"customerId\":\"%s\",\"branchId\":\"%s\",\"showStockQty\":true}".formatted(customerId, branch);
    }

    private String give(UUID customerId) throws Exception {
        return text(staff(post(STAFF).contentType(JSON).content(access(customerId))).andExpect(status().isCreated()));
    }

    private static String token(String given) {
        String link = JsonPath.read(given, "$.link");
        return link.substring(link.indexOf("link=") + 5);
    }

    private Cookie activate(String given) throws Exception {
        mvc.perform(get(PORTAL + "/links/" + token(given))).andExpect(status().isOk());
        Cookie c = mvc.perform(post(PORTAL + "/links/" + token(given)).contentType(JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("meno_portal");
        assertThat(c).isNotNull();
        assertThat(c.isHttpOnly()).isTrue();
        assertThat(c.getPath()).isEqualTo(PORTAL);
        return c;
    }

    private ResultActions signIn(String code, String password) throws Exception {
        return mvc.perform(post(PORTAL + "/sign-in").contentType(JSON).content("{\"shopCode\":\"%s\",\"password\":\"%s\"}".formatted(code, password)));
    }

    private String lines(String qty) {
        return "\"lines\":[{\"itemId\":\"%s\",\"qty\":\"%s\"}]".formatted(item, qty);
    }

    private String quoteRef(Cookie me, String qty) throws Exception {
        return JsonPath.read(text(mvc.perform(post(PORTAL + "/quote").cookie(me).contentType(JSON).content("{" + lines(qty) + "}")).andExpect(status().isOk())), "$.quoteRef");
    }

    private String order(String qty, String ref) {
        return "{\"quoteRef\":\"%s\",%s}".formatted(ref, lines(qty));
    }

    private ResultActions place(Cookie me, String key, String body) throws Exception {
        return mvc.perform(post(PORTAL + "/orders").cookie(me).contentType(JSON).header("Idempotency-Key", key).content(body));
    }

    private ResultActions withdraw(Cookie me, String id) throws Exception {
        return mvc.perform(post(PORTAL + "/orders/" + id + "/withdraw").cookie(me).contentType(JSON).content("{\"reason\":\"Ordered twice\"}"));
    }

    private ResultActions staff(MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header("Authorization", dist.bearer()));
    }

    private static String text(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private static void run(SignedUp who, Runnable work) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            work.run();
            return null;
        });
    }

    private static <T> T as(SignedUp who, java.util.function.Supplier<T> work) {
        return TenantContext.callAs(who.tenantId(), who.userId(), work);
    }

    private int count(String sql) {
        return as(dist, () -> jdbc.queryForObject(sql, Integer.class));
    }

    private UUID books(SignedUp who) throws Exception {
        UUID company = Uuids.v7();
        UUID id = Uuids.v7();
        UUID fy = Uuids.v7();
        run(who, () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Distributors', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    id, who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""", fy, who.tenantId(), company);
        });
        mvc.perform(post("/api/v1/number-series").header("Authorization", who.bearer()).contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"SO\",\"fyId\":\"%s\",\"prefix\":\"SO\",\"padding\":5}".formatted(id, fy))).andExpect(status().isCreated());
        return id;
    }

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        run(who, () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'RETAILER', ?, true, now(), now())",
                id, who.tenantId(), name));
        return id;
    }
}
