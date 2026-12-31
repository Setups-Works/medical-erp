package com.setupsworks.marunthagam.modules.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * MKT-03 end to end over two businesses: the code, the distributor's live rate, scheme and stock, the purchase order that
 * arrives as a sales order, the answer, taking it back, and that a third business sees none of it.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=trade-terms" })
@AutoConfigureMockMvc
class DistributorOrderIntegrationTest {

    private static final String LINKS = "/api/v1/trade-connections";
    private static final String ORDERS = "/api/v1/distributor-orders";
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    EmailSender email;

    private SignedUp shop;
    private SignedUp dist;
    private UUID shopBranch;
    private UUID distBranch;
    private UUID customer;
    private UUID supplier;
    private UUID theirItem;
    private UUID ourItem;

    @BeforeEach
    void twoBusinesses() throws Exception {
        shop = CrossTenantSupport.signUp(mvc, "trade-shop", "trade-terms");
        dist = CrossTenantSupport.signUp(mvc, "trade-dist", "trade-terms");
        shopBranch = books(shop, "PO");
        distBranch = books(dist, "SO");
        supplier = party(shop, "SUPPLIER", "Our Distributor");
        customer = party(dist, "RETAILER", "The Shop");
        ourItem = item(shop, "Amoxicillin 500");
        theirItem = item(dist, "Amoxicillin 500");
        UUID list = Uuids.v7();
        UUID group = Uuids.v7();
        run(dist, () -> {
            jdbc.update("insert into price_list (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Retail', true, now(), now())", list, dist.tenantId());
            jdbc.update("insert into price_list_item (price_list_id, tenant_id, item_id, rate, created_at, updated_at) values (?, ?, ?, 80, now(), now())", list, dist.tenantId(), theirItem);
            jdbc.update("insert into party_group (id, tenant_id, name, price_list_id, created_at, updated_at) values (?, ?, 'Shops', ?, now(), now())", group, dist.tenantId(), list);
            jdbc.update("update party set party_group_id = ? where id = ?", group, customer);
            jdbc.update("""
                    insert into free_qty_scheme (id, tenant_id, item_id, applies_to, buy_qty, free_qty, valid_from, active, created_at, updated_at)
                    values (?, ?, ?, 'SALE', 10, 1, current_date - 5, true, now(), now())""", Uuids.v7(), dist.tenantId(), theirItem);
            UUID batch = Uuids.v7();
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 400, 100, 60, 'ACTIVE', now(), now())", batch, dist.tenantId(), distBranch, theirItem);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 40, now(), now())", batch, dist.tenantId(), distBranch);
        });
    }

    @Test
    void anOrderArrivesAtTheDistributorAndItsAnswerComesBack() throws Exception {
        String link = link();
        call(get(ORDERS + "/connections/" + link + "/items?q=amox"), shop).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].rate").value("80.0000")).andExpect(jsonPath("$.items[0].stockQty").value("40"))
                .andExpect(jsonPath("$.items[0].freeScheme").value("10 + 1 free"))
                .andExpect(jsonPath("$.items[0].match.itemId").value(ourItem.toString()))
                .andExpect(jsonPath("$.items[0].match.matchedBy").value("NAME"));

        String key = UUID.randomUUID().toString();
        String body = order(link, "20", quoteRef(link, "20"));
        String placed = text(call(post(ORDERS).contentType(JSON).header("Idempotency-Key", key).content(body), shop)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.total").value("1600.0000")).andExpect(jsonPath("$.lines[0].freeQty").value("2"))
                .andExpect(jsonPath("$.purchaseOrderStatus").value("ISSUED")));
        String id = JsonPath.read(placed, "$.id");
        // The same key again: the same order, one on each side.
        call(post(ORDERS).contentType(JSON).header("Idempotency-Key", key).content(body), shop).andExpect(jsonPath("$.id").value(id));
        assertThat(count(shop, "select count(*) from purchase_order")).isEqualTo(1);
        assertThat(count(dist, "select count(*) from sales_order where source = 'MENO' and created_by is null")).isEqualTo(1);
        assertThat(count(dist, "select count(*) from audit_log where entity_type in ('SALES_ORDER', 'TRADE_CONNECTION') and (user_id = '"
                + shop.userId() + "')")).isZero();

        // It can't be cancelled quietly on the purchase order page.
        String po = JsonPath.read(placed, "$.purchaseOrderId");
        call(post("/api/v1/purchase-orders/" + po + "/cancel").contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"No\"}"), shop)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRADE_ORDER_WITHDRAW_FIRST"));

        String so = as(dist, () -> jdbc.queryForObject("select id::text from sales_order", String.class));
        call(post("/api/v1/sales-orders/" + so + "/confirm").header("If-Match", "\"0\""), dist).andExpect(status().isOk());
        call(get(ORDERS + "/" + id), shop).andExpect(jsonPath("$.status").value("ACCEPTED"));
        withdraw(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRADE_ORDER_ACCEPTED"));
        call(post("/api/v1/sales-orders/" + so + "/cancel").contentType(JSON).header("If-Match", "\"1\"").content("{\"reason\":\"Out of stock\"}"), dist)
                .andExpect(status().isOk());
        call(get(ORDERS + "/" + id), shop).andExpect(jsonPath("$.status").value("REFUSED")).andExpect(jsonPath("$.reason").value("Out of stock"));
        withdraw(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUSED")).andExpect(jsonPath("$.purchaseOrderStatus").value("CANCELLED"));
    }

    @Test
    void aRetailerTakesBackAnUnconfirmedOrderOnBothSides() throws Exception {
        String link = link();
        String id = JsonPath.read(text(place(link, "5").andExpect(status().isCreated())), "$.id");
        withdraw(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WITHDRAWN")).andExpect(jsonPath("$.purchaseOrderStatus").value("CANCELLED"));
        assertThat(count(dist, "select count(*) from sales_order where status = 'CANCELLED'")).isEqualTo(1);
    }

    @Test
    void aChangedPriceIsRefusedAndADistributorThatIsNotReadyLeavesTheOrderWaiting() throws Exception {
        String link = link();
        String ref = quoteRef(link, "5");
        run(dist, () -> jdbc.update("update price_list_item set rate = 81"));
        call(post(ORDERS).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString()).content(order(link, "5", ref)), shop)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRADE_RATE_CHANGED"));
        assertThat(count(shop, "select count(*) from purchase_order")).isZero();

        run(dist, () -> jdbc.update("update number_series set is_active = false"));
        String id = JsonPath.read(text(place(link, "5").andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.waitingFor").value("DISTRIBUTOR"))), "$.id");
        assertThat(count(dist, "select count(*) from sales_order")).isZero();
        run(dist, () -> jdbc.update("update number_series set is_active = true"));
        call(post(ORDERS + "/" + id + "/send"), shop).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT"));
        call(post(ORDERS + "/" + id + "/send"), shop).andExpect(jsonPath("$.status").value("SENT"));
        assertThat(count(dist, "select count(*) from sales_order")).isEqualTo(1);
    }

    @Test
    void stockIsHiddenWhenTheDistributorWantsItAndAnEndedLinkStopsOrders() throws Exception {
        String link = link();
        call(put(LINKS + "/" + link + "/stock-view").contentType(JSON).header("If-Match", "\"1\"").content("{\"showStockQty\":false}"), shop).andExpect(status().isNotFound());
        call(put(LINKS + "/" + link + "/stock-view").contentType(JSON).header("If-Match", "\"1\"").content("{\"showStockQty\":false}"), dist).andExpect(status().isOk());
        call(get(ORDERS + "/connections/" + link + "/items?q=amox"), shop).andExpect(jsonPath("$.items[0].stockQty").doesNotExist()).andExpect(jsonPath("$.items[0].inStock").value(true));
        call(post(LINKS + "/" + link + "/end").header("If-Match", "\"2\""), dist).andExpect(status().isNoContent());
        call(get(ORDERS + "/connections/" + link + "/items?q=amox"), shop).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRADE_LINK_ENDED"));
    }

    @Test
    void anotherBusinessSeesNothingAndACodeWorksOnce() throws Exception {
        String code = invite();
        call(post(LINKS + "/join").contentType(JSON).content(join(code, party(dist, "SUPPLIER", "Self"))), dist)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("TRADE_OWN_CODE"));
        String link = JsonPath.read(text(call(post(LINKS + "/join").contentType(JSON).content(join(code, supplier)), shop).andExpect(status().isOk())), "$.id");
        String id = JsonPath.read(text(place(link, "5").andExpect(status().isCreated())), "$.id");

        SignedUp other = CrossTenantSupport.signUp(mvc, "trade-other", "trade-terms");
        UUID otherSupplier = party(other, "SUPPLIER", "Someone");
        call(post(LINKS + "/join").contentType(JSON).content(join(code, otherSupplier)), other).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TRADE_CODE_INVALID"));
        call(get(LINKS), other).andExpect(jsonPath("$.distributors").isEmpty()).andExpect(jsonPath("$.retailers").isEmpty());
        call(post(LINKS + "/" + link + "/end").header("If-Match", "\"1\""), other).andExpect(status().isNotFound());
        call(get(ORDERS + "/connections/" + link + "/items?q=amox"), other).andExpect(status().isNotFound());
        call(get(ORDERS), other).andExpect(jsonPath("$.totalItems").value(0));
        call(get(ORDERS + "/" + id), other).andExpect(status().isNotFound());
        call(post(ORDERS + "/" + id + "/send"), other).andExpect(status().isNotFound());
        // The distributor is not the retailer: it can't open, search or order through the retailer's side.
        call(get(ORDERS + "/" + id), dist).andExpect(status().isNotFound());
        call(get(ORDERS + "/connections/" + link + "/items?q=amox"), dist).andExpect(status().isNotFound());
        assertThat(count(other, "select count(*) from trade_connection")).isZero();
        assertThat(count(other, "select count(*) from trade_order")).isZero();
        assertThat(count(dist, "select count(*) from trade_item_map")).isZero();
        mvc.perform(get(LINKS)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private String invite() throws Exception {
        return JsonPath.read(text(call(post(LINKS + "/invites").contentType(JSON).content(
                "{\"customerId\":\"%s\",\"branchId\":\"%s\",\"showStockQty\":true}".formatted(customer, distBranch)), dist)
                .andExpect(status().isCreated())), "$.code");
    }

    private String link() throws Exception {
        return JsonPath.read(text(call(post(LINKS + "/join").contentType(JSON).content(join(invite(), supplier)), shop)
                .andExpect(status().isOk())), "$.id");
    }

    private static String join(String code, UUID supplierId) {
        return "{\"code\":\"%s\",\"supplierId\":\"%s\"}".formatted(code, supplierId);
    }

    private String lines(String qty) {
        return "\"lines\":[{\"distributorItemId\":\"%s\",\"qty\":\"%s\"}]".formatted(theirItem, qty);
    }

    private String quoteRef(String link, String qty) throws Exception {
        return JsonPath.read(text(call(post(ORDERS + "/connections/" + link + "/quote").contentType(JSON).content("{" + lines(qty) + "}"), shop)
                .andExpect(status().isOk())), "$.quoteRef");
    }

    private String order(String link, String qty, String ref) {
        return "{\"connectionId\":\"%s\",\"branchId\":\"%s\",\"quoteRef\":\"%s\",%s}".formatted(link, shopBranch, ref, lines(qty));
    }

    private ResultActions place(String link, String qty) throws Exception {
        return call(post(ORDERS).contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                .content(order(link, qty, quoteRef(link, qty))), shop);
    }

    private ResultActions withdraw(String id) throws Exception {
        return call(post(ORDERS + "/" + id + "/withdraw").contentType(JSON).content("{\"reason\":\"Ordered twice\"}"), shop);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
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

    private int count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    /** Company, branch, financial year around today and the number series; returns the branch. */
    private UUID books(SignedUp who, String docType) throws Exception {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        run(who, () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at)
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""", fy, who.tenantId(), company);
        });
        call(post("/api/v1/number-series").contentType(JSON).content(
                "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}".formatted(branch, docType, fy, docType)), who)
                .andExpect(status().isCreated());
        return branch;
    }

    private UUID party(SignedUp who, String type, String name) {
        UUID id = Uuids.v7();
        run(who, () -> {
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, ?, ?, true, now(), now())",
                    id, who.tenantId(), type, name);
        });
        return id;
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        run(who, () -> {
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, true, now(), now())", id, who.tenantId(), name);
        });
        return id;
    }
}
