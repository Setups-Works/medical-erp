package com.setupsworks.marunthagam.modules.fieldsales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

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
 * MOB-02 end to end: a login becomes a salesman, sees only that salesman's customers, records visits, takes orders at the
 * customer's own rate, sends one twice, and is held back when a rate the customer saw has changed.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=portal-terms", "meno.security.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class FieldSalesIntegrationTest {

    private static final String BASE = "/api/v1/field-sales";
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    EmailSender email;

    private SignedUp dist;
    private UUID branch;
    private UUID salesman;
    private UUID other;
    private UUID customer;
    private UUID stranger;
    private UUID item;
    private UUID noRate;

    @BeforeEach
    void aSalesmanWithARoute() throws Exception {
        dist = CrossTenantSupport.signUp(mvc, "field-dist", "portal-terms");
        branch = books(dist);
        customer = party(dist, "Corner Medicals");
        stranger = party(dist, "Far Away Medicals");
        salesman = Uuids.v7();
        other = Uuids.v7();
        item = Uuids.v7();
        noRate = Uuids.v7();
        UUID list = Uuids.v7();
        UUID group = Uuids.v7();
        UUID batch = Uuids.v7();
        UUID route = Uuids.v7();
        run(dist, () -> {
            UUID t = dist.tenantId();
            jdbc.update("insert into salesman (id, tenant_id, code, name, created_at, updated_at) values (?, ?, 'S1', 'Test Salesman', now(), now()), (?, ?, 'S2', 'Other Salesman', now(), now())", salesman, t, other, t);
            jdbc.update("insert into sales_route (id, tenant_id, name, created_at, updated_at) values (?, ?, 'North', now(), now())", route, t);
            jdbc.update("insert into route_visit_day (tenant_id, route_id, weekday) values (?, ?, extract(isodow from now() at time zone 'Asia/Kolkata')::int)", t, route);
            jdbc.update("insert into customer_sales_setup (tenant_id, party_id, route_id, salesman_id, created_at, updated_at) values (?, ?, ?, ?, now(), now())", t, customer, route, salesman);
            jdbc.update("insert into customer_sales_setup (tenant_id, party_id, salesman_id, created_at, updated_at) values (?, ?, ?, now(), now())", t, stranger, other);
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Amoxicillin 500', true, now(), now()), (?, ?, 'Amoxicillin drops', true, now(), now())", item, t, noRate, t);
            jdbc.update("insert into price_list (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Retail', true, now(), now())", list, t);
            jdbc.update("insert into price_list_item (price_list_id, tenant_id, item_id, rate, created_at, updated_at) values (?, ?, ?, 80, now(), now())", list, t, item);
            jdbc.update("insert into party_group (id, tenant_id, name, price_list_id, created_at, updated_at) values (?, ?, 'Shops', ?, now(), now())", group, t, list);
            jdbc.update("update party set party_group_id = ?, credit_limit = 1000 where id = ?", group, customer);
            jdbc.update("""
                    insert into free_qty_scheme (id, tenant_id, item_id, applies_to, buy_qty, free_qty, valid_from, active, created_at, updated_at)
                    values (?, ?, ?, 'SALE', 10, 1, current_date - 5, true, now(), now())""", Uuids.v7(), t, item);
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 400, 100, 60, 'ACTIVE', now(), now())", batch, t, branch, item);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 40, now(), now())", batch, t, branch);
        });
    }

    @Test
    void aLoginIsLinkedAndSeesItsOwnDay() throws Exception {
        owner(get(BASE + "/me")).andExpect(status().isOk()).andExpect(jsonPath("$.salesmanId").doesNotExist()).andExpect(jsonPath("$.canLinkLogins").value(true))
                .andExpect(jsonPath("$.outcomes.length()").value(4));
        owner(get(BASE + "/day")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FIELD_NOT_LINKED"));
        link(salesman);
        owner(get(BASE + "/logins")).andExpect(jsonPath("$.salesmen[?(@.salesmanName == 'Test Salesman')].userId").value(dist.userId().toString()));
        owner(put(BASE + "/logins/" + other).contentType(JSON).content("{\"userId\":\"" + dist.userId() + "\"}")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_LOGIN_TAKEN"));
        owner(get(BASE + "/day")).andExpect(status().isOk()).andExpect(jsonPath("$.customers.length()").value(1)).andExpect(jsonPath("$.customers[0].name").value("Corner Medicals"))
                .andExpect(jsonPath("$.customers[0].route").value("North")).andExpect(jsonPath("$.customers[0].today").value(true));
        owner(get(BASE + "/customers/" + customer)).andExpect(status().isOk()).andExpect(jsonPath("$.creditLimit").value("1000.0000"))
                .andExpect(jsonPath("$.available").value("1000.0000")).andExpect(jsonPath("$.usual").isEmpty());
        owner(get(BASE + "/item-names")).andExpect(jsonPath("$.items.length()").value(2));
        String found = text(owner(get(BASE + "/customers/" + customer + "/items?q=amox")).andExpect(status().isOk()));
        assertThat(found).contains("80.0000", "10 + 1 free").doesNotContain("landed", "cost", "margin");
        owner(put(BASE + "/logins/" + salesman).contentType(JSON).content("{}")).andExpect(status().isOk());
        owner(get(BASE + "/day")).andExpect(status().isConflict());
    }

    @Test
    void anOrderIsPricedPlacedOnceAndAnswered() throws Exception {
        link(salesman);
        owner(post(BASE + "/customers/" + customer + "/quote").contentType(JSON).content("{\"lines\":[" + line(item, "20", null) + "]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value("1600.0000")).andExpect(jsonPath("$.lines[0].freeQty").value("2")).andExpect(jsonPath("$.overLimit").value(true));
        UUID id = UUID.randomUUID();
        String body = visit(id, customer, line(item, "20", "80"));
        String order = JsonPath.read(text(send(body).andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("ORDER"))
                .andExpect(jsonPath("$.order.status").value("SENT")).andExpect(jsonPath("$.order.total").value("1600.0000")).andExpect(jsonPath("$.canWithdraw").value(true))), "$.order.id");
        send(body).andExpect(status().isOk()).andExpect(jsonPath("$.order.id").value(order));
        assertThat(count("select count(*) from sales_order")).isEqualTo(1);
        assertThat(count("select count(*) from sales_order where source = 'VISIT' and status = 'DRAFT'")).isEqualTo(1);
        owner(get(BASE + "/day")).andExpect(jsonPath("$.customers[0].visitedToday").value("ORDER"))
                .andExpect(jsonPath("$.orders").value(1)).andExpect(jsonPath("$.orderValue").value("1600.0000"));
        owner(get(BASE + "/customers/" + customer)).andExpect(jsonPath("$.usual[0].netRate").value("80.0000"));
        owner(get(BASE + "/team")).andExpect(jsonPath("$.salesmen[?(@.salesmanName == 'Test Salesman')].value").value("1600.0000"))
                .andExpect(jsonPath("$.salesmen[?(@.salesmanName == 'Test Salesman')].planned").value(1));
        owner(post(BASE + "/visits/" + id + "/withdraw").contentType(JSON).content("{\"reason\":\"Ordered twice\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("CANCELLED"));
        owner(get(BASE + "/day")).andExpect(jsonPath("$.orders").value(0)).andExpect(jsonPath("$.orderValue").value("0.0000"));
        owner(post(BASE + "/visits/" + id + "/withdraw").contentType(JSON).content("{\"reason\":\"Again\"}")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FIELD_ORDER_ANSWERED"));
    }

    @Test
    void whatTheCustomerSawMustStillBeTrue() throws Exception {
        link(salesman);
        UUID id = UUID.randomUUID();
        send(visit(id, customer, line(item, "5", "79.5"))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FIELD_RATE_CHANGED"))
                .andExpect(jsonPath("$.changes[0].seenNetRate").value("79.5000")).andExpect(jsonPath("$.changes[0].netRate").value("80.0000"));
        assertThat(count("select count(*) from field_visit") + count("select count(*) from sales_order")).isZero();
        send(visit(id, customer, line(noRate, "5", null))).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("FIELD_ITEM_NO_RATE"));
        // Taken without a price on the phone: placed at today's.
        send(visit(id, customer, line(item, "5", null))).andExpect(status().isOk()).andExpect(jsonPath("$.order.total").value("400.0000"));
    }

    @Test
    void aVisitWithoutAnOrderSaysHowItEnded() throws Exception {
        link(salesman);
        send(ended(UUID.randomUUID(), "SHOP_SHUT", "now")).andExpect(status().isOk()).andExpect(jsonPath("$.outcomeLabel").value("Shop was shut")).andExpect(jsonPath("$.order").doesNotExist());
        send(ended(UUID.randomUUID(), "ORDER", "now")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FIELD_OUTCOME_INVALID"));
        send(ended(UUID.randomUUID(), "NO_ORDER", "late")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FIELD_VISIT_TIME_INVALID"));
        send(visit(UUID.randomUUID(), stranger, line(item, "5", null))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("FIELD_CUSTOMER_NOT_FOUND"));
        owner(get(BASE + "/visits")).andExpect(jsonPath("$.totalItems").value(1));
        owner(get(BASE + "/visits?from=2026-02-02&to=2026-02-01")).andExpect(status().isBadRequest());
    }

    @Test
    void anotherSalesmanOrBusinessSeesNothing() throws Exception {
        link(salesman);
        UUID id = UUID.randomUUID();
        send(visit(id, customer, line(item, "5", "80"))).andExpect(status().isOk());

        // The same person working as another salesman: neither the customer nor the id is theirs to use.
        owner(put(BASE + "/logins/" + salesman).contentType(JSON).content("{}")).andExpect(status().isOk());
        link(other);
        owner(get(BASE + "/customers/" + customer)).andExpect(status().isNotFound());
        send(visit(id, customer, line(item, "5", "80"))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FIELD_VISIT_ID_USED"));
        owner(get(BASE + "/visits")).andExpect(jsonPath("$.totalItems").value(0));
        owner(get(BASE + "/day")).andExpect(jsonPath("$.orders").value(0)).andExpect(jsonPath("$.orderValue").value("0.0000"));
        owner(get(BASE + "/visits?team=true")).andExpect(jsonPath("$.totalItems").value(1));
        owner(post(BASE + "/visits/" + id + "/withdraw").contentType(JSON).content("{\"reason\":\"Mine\"}")).andExpect(status().isNotFound());

        SignedUp rival = CrossTenantSupport.signUp(mvc, "field-rival", "portal-terms");
        as(rival, get(BASE + "/visits?team=true")).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        as(rival, get(BASE + "/visits/" + id)).andExpect(status().isNotFound());
        as(rival, get(BASE + "/day")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FIELD_NOT_LINKED"));
        as(rival, put(BASE + "/logins/" + salesman).contentType(JSON).content("{\"userId\":\"" + rival.userId() + "\"}")).andExpect(status().isNotFound());
        assertThat(TenantContext.callAs(rival.tenantId(), rival.userId(), () -> jdbc.queryForObject("select count(*) from field_visit", Integer.class))).isZero();
        assertThat(TenantContext.callAs(rival.tenantId(), rival.userId(), () -> jdbc.queryForObject("select count(*) from salesman_login", Integer.class))).isZero();
        mvc.perform(get(BASE + "/day")).andExpect(status().isUnauthorized());
    }

    @Test
    void aSalesRepresentativeMayOnlyWorkTheirOwnCustomers() {
        assertThat(jdbc.queryForList("select permission_code from role_permission where role = 'SALES_REP' and tenant_id is null", String.class))
                .containsExactlyInAnyOrder("fieldsales.visit.manage", "payment.collection.record");
    }

    // ---------------------------------------------------------------- helpers

    private void link(UUID salesmanId) throws Exception {
        owner(put(BASE + "/logins/" + salesmanId).contentType(JSON).content("{\"userId\":\"" + dist.userId() + "\"}")).andExpect(status().isOk());
    }

    private static String line(UUID itemId, String qty, String netRate) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\"%s}".formatted(itemId, qty, netRate == null ? "" : ",\"netRate\":\"" + netRate + "\",\"freeScheme\":\"10 + 1 free\"");
    }

    private static String visit(UUID id, UUID customerId, String lines) {
        return "{\"id\":\"%s\",\"customerId\":\"%s\",\"visitedAt\":\"%s\",\"takenOffline\":true,\"lines\":[%s]}".formatted(id, customerId, Instant.now(), lines);
    }

    private String ended(UUID id, String outcome, String when) {
        return "{\"id\":\"%s\",\"customerId\":\"%s\",\"visitedAt\":\"%s\",\"outcome\":\"%s\"}".formatted(id, customer,
                "late".equals(when) ? Instant.now().minus(Duration.ofDays(9)) : Instant.now(), outcome);
    }

    private ResultActions send(String body) throws Exception {
        return owner(post(BASE + "/visits").contentType(JSON).content(body));
    }

    private ResultActions owner(MockHttpServletRequestBuilder req) throws Exception {
        return as(dist, req);
    }

    private ResultActions as(SignedUp who, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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
