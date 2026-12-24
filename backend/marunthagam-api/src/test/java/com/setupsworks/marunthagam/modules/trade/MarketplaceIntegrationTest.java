package com.setupsworks.marunthagam.modules.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
 * PUR-18 over two businesses and a distributor who is not on Marunthagam: compare a live offer with a price list and a rate
 * contract, order from both in one go, and that a third business sees none of it.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=market-terms" })
@AutoConfigureMockMvc
class MarketplaceIntegrationTest {

    private static final String LINKS = "/api/v1/trade-connections";
    private static final String MARKET = "/api/v1/marketplace";
    private static final String OFFERS = "/api/v1/supplier-offers";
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
    private UUID offlineSupplier;
    private UUID theirItem;
    private UUID ourItem;

    @BeforeEach
    void twoBusinesses() throws Exception {
        shop = CrossTenantSupport.signUp(mvc, "market-shop", "market-terms");
        dist = CrossTenantSupport.signUp(mvc, "market-dist", "market-terms");
        shopBranch = books(shop, "PO");
        distBranch = books(dist, "SO");
        supplier = party(shop, "SUPPLIER", "Our Distributor");
        offlineSupplier = party(shop, "SUPPLIER", "Paper Pharma");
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
    void oneBasketBecomesOneOrderPerDistributorOnAndOffMeno() throws Exception {
        String link = link();
        UUID other = item(shop, "Paracetamol 650");
        load(offlineSupplier, """
                {"code":"AX5","name":"Amoxicillin 500","rate":"78","schemeBuy":"10","schemeFree":"2","stockQty":"15"},
                {"code":"PC6","name":"Paracetamol 650","rate":"20","discountPct":"10"},
                {"name":"Something Else","rate":"5"}""").andExpect(status().isOk())
                .andExpect(jsonPath("$.lineCount").value(3)).andExpect(jsonPath("$.unmatched").value(1));

        // Live from Marunthagam and from the list, under our one medicine; the net rate decides until a quantity is known.
        call(get(MARKET + "/items?q=amox"), shop).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(ourItem.toString()))
                .andExpect(jsonPath("$.items[0].offers.length()").value(2))
                .andExpect(jsonPath("$.items[0].offers[0].source").value("LIST"))
                .andExpect(jsonPath("$.items[0].offers[0].best").value(true))
                .andExpect(jsonPath("$.items[0].offers[1].source").value("MENO"))
                .andExpect(jsonPath("$.items[0].offers[1].rate").value("80.0000"))
                .andExpect(jsonPath("$.items[0].offers[1].stockQty").value("40"));

        String meno = "Marunthagam:" + link + ":" + theirItem;
        String listed = "LIST:" + offer("AX5") + ":" + offlineSupplier;
        String para = "LIST:" + offer("PC6") + ":" + offlineSupplier;
        // 10 + 2 free at 78 is the cheapest; for 20 the paper distributor has too little, so Marunthagam wins with 20 + 2 free.
        compare(ourItem, "10", meno, listed).andExpect(jsonPath("$.items[0].offers[0].key").value(listed))
                .andExpect(jsonPath("$.items[0].offers[0].freeQty").value("2"))
                .andExpect(jsonPath("$.items[0].offers[0].unitCost").value("65.0000"));
        compare(ourItem, "20", meno, listed).andExpect(jsonPath("$.items[0].offers[0].key").value(meno))
                .andExpect(jsonPath("$.items[0].offers[0].amount").value("1600.0000"))
                .andExpect(jsonPath("$.items[0].offers[1].shortOfStock").value(true));

        String key = UUID.randomUUID().toString();
        String stale = basket(line(ourItem, "20", meno, "1500", "2"), line(other, "3", para, "54", "0"));
        place(stale, key).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRADE_RATE_CHANGED"));
        assertThat(count(shop, "select count(*) from purchase_order")).isZero();

        String good = basket(line(ourItem, "20", meno, "1600.0000", "2"), line(other, "3", para, "54", "0"));
        String placed = text(place(good, key).andExpect(status().isCreated()).andExpect(jsonPath("$.orders.length()").value(2))
                .andExpect(jsonPath("$.orders[0].status").value("SENT")).andExpect(jsonPath("$.orders[0].total").value("1600.0000"))
                .andExpect(jsonPath("$.orders[1].status").value("ISSUED")).andExpect(jsonPath("$.orders[1].distributorName").value("Paper Pharma"))
                .andExpect(jsonPath("$.orders[1].itemIds[0]").value(other.toString()))
                .andExpect(jsonPath("$.orders[1].total").value("54.0000")));
        assertThat(count(dist, "select count(*) from sales_order where source = 'MENO'")).isEqualTo(1);
        assertThat(as(shop, () -> jdbc.queryForObject("select rate from purchase_order_line where item_id = ?", java.math.BigDecimal.class, other)))
                .isEqualByComparingTo("18");
        // The same request again makes nothing new, even after the price list was replaced.
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"70\"}").andExpect(status().isOk());
        place(good, key).andExpect(status().isCreated())
                .andExpect(jsonPath("$.orders[1].purchaseOrderNo").value(JsonPath.<String>read(placed, "$.orders[1].purchaseOrderNo")));
        assertThat(count(shop, "select count(*) from purchase_order")).isEqualTo(2);
    }

    @Test
    void freeGoodsAreWrittenOnTheOrderAndAContractBeatsADearerList() throws Exception {
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"78\"}").andExpect(status().isOk());
        contract(offlineSupplier, "70", "5", "1");
        String key = "LIST:" + offer(null) + ":" + offlineSupplier;
        compare(ourItem, "10", key).andExpect(jsonPath("$.items[0].offers[0].contractRate").value(true))
                .andExpect(jsonPath("$.items[0].offers[0].amount").value("700.0000"))
                .andExpect(jsonPath("$.items[0].offers[0].freeQty").value("2"));
        place(basket(line(ourItem, "10", key, "700", "2")), UUID.randomUUID().toString()).andExpect(status().isCreated());
        assertThat(as(shop, () -> jdbc.queryForObject("select notes from purchase_order", String.class))).contains("2 free Amoxicillin 500");

        // Without a list the contract alone is offered, with nothing known about stock.
        String version = as(shop, () -> jdbc.queryForObject("select version::text from supplier_offer_list", String.class));
        call(delete(OFFERS + "/lists/" + offlineSupplier).header("If-Match", "\"" + version + "\""), shop).andExpect(status().isNoContent());
        call(get(MARKET + "/items?q=amox"), shop).andExpect(jsonPath("$.items[0].offers[0].source").value("CONTRACT"))
                .andExpect(jsonPath("$.items[0].offers[0].inStock").doesNotExist());
        compare(ourItem, "10", "CONTRACT:" + offlineSupplier).andExpect(jsonPath("$.items[0].offers[0].amount").value("700.0000"));
    }

    @Test
    void aMatchIsRememberedAndAnExpiredListIsNotCompared() throws Exception {
        load(offlineSupplier, "{\"code\":\"Z9\",\"name\":\"Amoxy caps\",\"rate\":\"60\"}").andExpect(jsonPath("$.unmatched").value(1));
        call(get(MARKET + "/items?q=amoxy"), shop).andExpect(jsonPath("$.items[0].itemId").doesNotExist())
                .andExpect(jsonPath("$.items[0].offers[0].problem").value("NOT_MATCHED"));
        call(post(OFFERS + "/lines/" + offer("Z9") + "/match").contentType(JSON).content("{\"itemId\":\"" + ourItem + "\"}"), shop)
                .andExpect(status().isOk()).andExpect(jsonPath("$.matchedBy").value("PERSON"));
        load(offlineSupplier, "{\"code\":\"z9\",\"name\":\"Amoxy capsules\",\"rate\":\"61\"}").andExpect(jsonPath("$.unmatched").value(0));
        call(get(OFFERS + "/lists/" + offlineSupplier + "/lines"), shop).andExpect(jsonPath("$.items[0].matchedBy").value("CODE"))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 500"));
        run(shop, () -> jdbc.update("update supplier_offer_list set as_of = current_date - 20, valid_to = current_date - 5"));
        call(get(OFFERS + "/lists"), shop).andExpect(jsonPath("$.lists[0].expired").value(true));
        call(get(MARKET + "/items?q=amoxy"), shop).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void aBadLineOrDateIsRefusedAndTheOldListStays() throws Exception {
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"60\"}").andExpect(status().isOk());
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"0\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_OFFER_LINE_INVALID")).andExpect(jsonPath("$.field").value("lines[0].rate"));
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"6\",\"schemeBuy\":\"10\"}").andExpect(status().isBadRequest());
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"6\",\"discountPct\":\"101\"}").andExpect(status().isBadRequest());
        call(put(OFFERS + "/lists/" + offlineSupplier).contentType(JSON)
                .content("{\"asOf\":\"2020-01-01\",\"lines\":[{\"name\":\"A\",\"rate\":\"1\"}]}"), shop)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PURCHASE_OFFER_DATE_INVALID"));
        assertThat(count(shop, "select count(*) from supplier_offer where rate = 60")).isEqualTo(1);
    }

    @Test
    void aDistributorThatCantAnswerIsNamedAndTheOthersStillCompare() throws Exception {
        link();
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"78\"}").andExpect(status().isOk());
        TenantContext.callAsSystem(() -> jdbc.update("update tenant set status = 'SUSPENDED' where id = ?", dist.tenantId()));
        call(get(MARKET + "/items?q=amox"), shop).andExpect(status().isOk()).andExpect(jsonPath("$.unavailable.length()").value(1))
                .andExpect(jsonPath("$.items[0].offers[0].distributorName").value("Paper Pharma"));
    }

    @Test
    void anotherBusinessSeesAndOrdersNothing() throws Exception {
        String link = link();
        load(offlineSupplier, "{\"name\":\"Amoxicillin 500\",\"rate\":\"78\"}").andExpect(status().isOk());
        String listed = offer(null);
        SignedUp other = CrossTenantSupport.signUp(mvc, "market-other", "market-terms");
        UUID theirs = item(other, "Amoxicillin 500");
        call(get(MARKET + "/items?q=amox"), other).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        call(get(OFFERS + "/lists"), other).andExpect(jsonPath("$.lists").isEmpty());
        call(get(OFFERS + "/lists/" + offlineSupplier + "/lines"), other).andExpect(status().isNotFound());
        call(post(OFFERS + "/lines/" + listed + "/match").contentType(JSON).content("{\"itemId\":\"" + theirs + "\"}"), other)
                .andExpect(status().isNotFound());
        call(put(OFFERS + "/lists/" + offlineSupplier).contentType(JSON).content(list("{\"name\":\"A\",\"rate\":\"1\"}")), other)
                .andExpect(status().isNotFound());
        call(delete(OFFERS + "/lists/" + offlineSupplier).header("If-Match", "\"0\""), other).andExpect(status().isNotFound());
        for (String key : new String[] { "Marunthagam:" + link + ":" + theirItem, "LIST:" + listed + ":" + offlineSupplier, "CONTRACT:" + offlineSupplier }) {
            call(post(MARKET + "/compare").contentType(JSON).content(ask(theirs, "5", key)), other).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].offers").isEmpty());
            call(post(MARKET + "/orders").contentType(JSON).header("Idempotency-Key", UUID.randomUUID().toString())
                    .content("{\"lines\":[" + line(theirs, "5", key, "390", "0") + "]}"), other).andExpect(status().is4xxClientError());
        }
        assertThat(count(other, "select count(*) from supplier_offer")).isZero();
        assertThat(count(other, "select count(*) from purchase_order")).isZero();
        mvc.perform(get(MARKET + "/items?q=amox")).andExpect(status().isUnauthorized());
        mvc.perform(get(OFFERS + "/lists")).andExpect(status().isUnauthorized());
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

    private ResultActions load(UUID supplierId, String lines) throws Exception {
        return call(put(OFFERS + "/lists/" + supplierId).contentType(JSON).content(list(lines)), shop);
    }

    private static String list(String lines) {
        return "{\"asOf\":\"%s\",\"lines\":[%s]}".formatted(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")), lines);
    }

    private String offer(String code) {
        return as(shop, () -> code == null ? jdbc.queryForObject("select id::text from supplier_offer", String.class)
                : jdbc.queryForObject("select id::text from supplier_offer where supplier_code = ?", String.class, code));
    }

    private void contract(UUID supplierId, String rate, String buy, String free) {
        run(shop, () -> jdbc.update("""
                insert into supplier_rate_contract (id, tenant_id, party_id, item_id, agreed_rate, scheme_buy, scheme_free, valid_from, created_at, updated_at)
                values (?, ?, ?, ?, ?::numeric, ?::numeric, ?::numeric, current_date - 5, now(), now())""", Uuids.v7(), shop.tenantId(), supplierId, ourItem, rate, buy, free));
    }

    private static String ask(UUID itemId, String qty, String... keys) {
        return "{\"lines\":[{\"itemId\":\"%s\",\"qty\":\"%s\",\"offerKeys\":[\"%s\"]}]}".formatted(itemId, qty, String.join("\",\"", keys));
    }

    private ResultActions compare(UUID itemId, String qty, String... keys) throws Exception {
        return call(post(MARKET + "/compare").contentType(JSON).content(ask(itemId, qty, keys)), shop).andExpect(status().isOk());
    }

    private static String line(UUID itemId, String qty, String key, String amount, String free) {
        return "{\"itemId\":\"%s\",\"qty\":\"%s\",\"offerKey\":\"%s\",\"amount\":\"%s\",\"freeQty\":\"%s\"}".formatted(itemId, qty, key, amount, free);
    }

    private String basket(String... lines) {
        return "{\"branchId\":\"%s\",\"lines\":[%s]}".formatted(shopBranch, String.join(",", lines));
    }

    private ResultActions place(String body, String key) throws Exception {
        return call(post(MARKET + "/orders").contentType(JSON).header("Idempotency-Key", key).content(body), shop);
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
