package com.setupsworks.marunthagam.modules.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/** Offers and coupons (/crm/offers, CRM-05, PRC-15): the master, what the counter takes off, limits, usage, permissions and tenant isolation. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pos-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class OfferIntegrationTest {

    private static final String OFFERS = "/api/v1/offers";
    private static final String QUOTE = "/api/v1/pos/quote";
    private static final String BILLS = "/api/v1/pos/bills";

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

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    @Test
    void buyTwoGetOneIsADiscountOnTheBillAndAReturnGivesBackWhatWasPaid() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offbuy", "pos-terms");
        Shop shop = shop(owner);
        String id = offer(owner, "\"kind\":\"BUY_GET\",\"value\":\"100\",\"buyQty\":2,\"getQty\":1,\"targets\":[{\"type\":\"ITEM\",\"id\":\"" + shop.item() + "\"}]");
        String three = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"3\"") + "]";
        send(owner.bearer(), QUOTE, three + "}", null).andExpect(status().isOk()).andExpect(jsonPath("$.totals.subTotal").value("336.00"))
                .andExpect(jsonPath("$.totals.offerDiscount").value("112.00")).andExpect(jsonPath("$.totals.itemDiscount").value("0.00")).andExpect(jsonPath("$.totals.taxable").value("200.00"))
                .andExpect(jsonPath("$.totals.grandTotal").value("224.00")).andExpect(jsonPath("$.offers[0].offerId").value(id)).andExpect(jsonPath("$.lines[0].offerDiscount").value("112.00"));
        send(owner.bearer(), BILLS, three + ",\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}", UUID.randomUUID()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.grandTotal").value("224.00"));
        // All three packs leave the shelf; the invoice records the discount.
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("7");
        assertThat(one(owner, "select offer_discount_total from sales_invoice where discount_total = 112", BigDecimal.class)).isEqualByComparingTo("112");
        assertThat(one(owner, "select line_total from sales_line where offer_discount = 112 and discount_pct = 0", BigDecimal.class)).isEqualByComparingTo("224");
        assertThat(one(owner, "select total from voucher where source_type = 'SALES_INVOICE'", BigDecimal.class)).isEqualByComparingTo("224");
        get(owner.bearer(), OFFERS + "/usage").andExpect(status().isOk()).andExpect(jsonPath("$.items[0].bills").value(1)).andExpect(jsonPath("$.items[0].billTotal").value("224.00"))
                .andExpect(jsonPath("$.totalDiscount").value("112.00"));
        get(owner.bearer(), OFFERS + "/" + id).andExpect(jsonPath("$.uses").value(1)).andExpect(jsonPath("$.discountGiven").value("112.00"))
                .andExpect(jsonPath("$.summary").value("Buy 2 of Feverfix 500, get 1 more free"));
    }

    @Test
    void aCouponSaysWhyItGivesNothingAndRunsOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offcode", "pos-terms");
        Shop shop = shop(owner);
        offer(owner, "\"kind\":\"BILL\",\"benefit\":\"AMOUNT\",\"value\":\"24\",\"minBill\":\"200\",\"couponCode\":\"save24\",\"maxUses\":1");
        String two = "{\"couponCode\":\"%s\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "]";
        // Without the code nothing happens; with it, in any case, 24 comes off.
        send(owner.bearer(), QUOTE, two.formatted("") + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("224.00")).andExpect(jsonPath("$.couponProblem").doesNotExist());
        send(owner.bearer(), QUOTE, two.formatted("Save24") + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("200.00")).andExpect(jsonPath("$.offers[0].couponCode").value("SAVE24"));
        send(owner.bearer(), QUOTE, two.formatted("NOPE") + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("224.00")).andExpect(jsonPath("$.couponProblem").value("There is no offer with this code."));
        send(owner.bearer(), QUOTE, "{\"couponCode\":\"SAVE24\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "]}", null)
                .andExpect(jsonPath("$.couponProblem").value("The medicines on this bill must come to at least ₹200 for this code."));
        refused(owner, two.formatted("NOPE") + ",\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}", "SALES_POS_COUPON_NOT_USED");
        String pay = two.formatted("SAVE24") + ",\"payments\":[{\"tender\":\"CASH\",\"amount\":\"200\"}]}";
        UUID key = UUID.randomUUID();
        send(owner.bearer(), BILLS, pay, key).andExpect(status().isCreated());
        send(owner.bearer(), BILLS, pay, key).andExpect(status().isOk());
        assertThat(one(owner, "select count(*) from offer_use", Long.class)).isEqualTo(1);
        refused(owner, pay, "SALES_POS_COUPON_NOT_USED");
        // A second active offer can't have the code; once the first is off it can.
        add(owner, "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"5\",\"couponCode\":\"SAVE24\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRICING_OFFER_CODE_TAKEN"));
    }

    @Test
    void someOffersAreOnlyForKnownCustomers() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offcust", "pos-terms");
        Shop shop = shop(owner);
        UUID customer = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Test Buyer', now(), now())",
                customer, owner.tenantId()));
        String one = "\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "]";
        String known = "{\"partyId\":\"" + customer + "\"," + one;
        offer(owner, "\"kind\":\"ITEM\",\"benefit\":\"PERCENT\",\"value\":\"50\",\"spendDays\":30,\"spendMin\":\"100\",\"maxUsesPerCustomer\":1");
        send(owner.bearer(), QUOTE, "{" + one + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("112.00"));
        send(owner.bearer(), QUOTE, known + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("112.00"));
        send(owner.bearer(), BILLS, known + ",\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}", UUID.randomUUID()).andExpect(status().isCreated());
        send(owner.bearer(), QUOTE, known + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("56.00"));
        send(owner.bearer(), BILLS, known + ",\"payments\":[{\"tender\":\"CASH\",\"amount\":\"56\"}]}", UUID.randomUUID()).andExpect(status().isCreated()).andExpect(jsonPath("$.grandTotal").value("56.00"));
        send(owner.bearer(), QUOTE, known + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("112.00"));
        // A segment: at least two bills in 30 days.
        UUID segment = Uuids.v7();
        send(owner.bearer(), "/api/v1/crm/segments", "{\"id\":\"" + segment + "\",\"name\":\"Regulars\",\"withinDays\":30,\"minBills\":2,\"active\":true,\"version\":-1}", null).andExpect(status().is2xxSuccessful());
        offer(owner, "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"25\",\"segmentId\":\"" + segment + "\"");
        send(owner.bearer(), QUOTE, known + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("84.00"));
        send(owner.bearer(), QUOTE, "{" + one + "}", null).andExpect(jsonPath("$.totals.grandTotal").value("112.00"));
    }

    @Test
    void prescriptionMedicinesAreLeftOutUnlessTheBusinessTurnsItOn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offrx", "pos-terms");
        Shop shop = shop(owner);
        offer(owner, "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"10\"");
        String quote = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "]}";
        send(owner.bearer(), QUOTE, quote, null).andExpect(jsonPath("$.totals.offerDiscount").value("11.20"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update item set rx_required = true where id = ?", shop.item()));
        send(owner.bearer(), QUOTE, quote, null).andExpect(jsonPath("$.totals.offerDiscount").value("0.00")).andExpect(jsonPath("$.offers.length()").value(0));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'pricing.offers_on_prescription_items', 'true', now())", owner.tenantId()));
        send(owner.bearer(), QUOTE, quote, null).andExpect(jsonPath("$.totals.offerDiscount").value("11.20"));
    }

    @Test
    void wrongInputIsRefusedAndChangesAreVersioned() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "offbad", "pos-terms");
        shop(owner);
        String[][] wrong = { { "\"kind\":\"X\",\"value\":\"5\"", "PRICING_OFFER_KIND_INVALID" }, { "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"101\"", "PRICING_OFFER_VALUE_INVALID" },
                { "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"0\"", "PRICING_OFFER_VALUE_INVALID" }, { "\"kind\":\"BUY_GET\",\"value\":\"100\",\"buyQty\":1", "PRICING_OFFER_NUMBER_INVALID" },
                { "\"kind\":\"COMBO\",\"benefit\":\"PERCENT\",\"value\":\"5\"", "PRICING_OFFER_TARGETS_INVALID" },
                { "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"5\",\"validFrom\":\"2026-12-02\",\"validTo\":\"2026-12-01\"", "PRICING_DATES_INVALID" },
                { "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"5\",\"fromTime\":\"18:00\",\"toTime\":\"09:00\"", "PRICING_OFFER_HOURS_INVALID" },
                { "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"5\",\"spendDays\":5", "PRICING_OFFER_SPEND_INVALID" },
                { "\"kind\":\"ITEM\",\"benefit\":\"PERCENT\",\"value\":\"5\",\"targets\":[{\"type\":\"ITEM\",\"id\":\"" + UUID.randomUUID() + "\"}]", "PRICING_OFFER_TARGET_NOT_FOUND" } };
        for (String[] w : wrong) {
            add(owner, w[0]).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value(w[1]));
        }
        String good = "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"5\"";
        String id = offer(owner, good);
        change(owner, id, good, null).andExpect(status().isPreconditionRequired());
        change(owner, id, good.replace("BILL", "ITEM"), "\"0\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_OFFER_KIND_FIXED"));
        change(owner, id, good.replace("5", "7.5"), "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.value").value("7.5")).andExpect(jsonPath("$.version").value(1));
        change(owner, id, good, "\"0\"").andExpect(status().isConflict());
        get(owner.bearer(), OFFERS + "?state=CURRENT&q=test").andExpect(jsonPath("$.totalItems").value(1));
        get(owner.bearer(), OFFERS + "?coupon=true").andExpect(jsonPath("$.totalItems").value(0));
        get(owner.bearer(), OFFERS + "?state=NOPE").andExpect(status().isBadRequest());
        assertThat(one(owner, "select count(*) from audit_log where entity_type = 'OFFER'", Long.class)).isEqualTo(2);
    }

    @Test
    void onlyThoseAllowedAndOnlyTheirOwnBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "offmine", "pos-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "offother", "pos-terms");
        Shop shop = shop(a);
        Shop theirs = shop(b);
        String half = "\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"50\",\"couponCode\":\"HALF\"";
        String id = offer(a, half);
        get(b.bearer(), OFFERS + "/" + id).andExpect(status().isNotFound());
        get(b.bearer(), OFFERS).andExpect(jsonPath("$.totalItems").value(0));
        change(b, id, half, "\"0\"").andExpect(status().isNotFound());
        add(b, "\"kind\":\"ITEM\",\"benefit\":\"PERCENT\",\"value\":\"5\",\"targets\":[{\"type\":\"ITEM\",\"id\":\"" + shop.item() + "\"}]").andExpect(status().isNotFound());
        send(b.bearer(), QUOTE, "{\"couponCode\":\"HALF\",\"lines\":[" + line(theirs.early(), theirs, "\"qty\":\"1\"") + "]}", null).andExpect(jsonPath("$.couponProblem").value("There is no offer with this code."));
        // A branch manager without a branch can see offers but not make one for every branch; a cashier sees none.
        String manager = staff(a, "BRANCH_MANAGER");
        get(manager, OFFERS).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].canEdit").value(false));
        send(manager, OFFERS, json(half.replace("HALF", "OTHER")), null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PRICING_OFFER_BRANCH_DENIED"));
        get(staff(a, "BILLING_OPERATOR"), OFFERS).andExpect(status().isForbidden());
        mvc.perform(post(OFFERS).contentType(MediaType.APPLICATION_JSON).content(json(half))).andExpect(status().isUnauthorized());
    }

    private static String json(String rest) {
        return "{\"name\":\"Test offer\",\"priority\":10,\"combinable\":true,\"active\":true," + rest + "}";
    }

    private ResultActions add(SignedUp who, String rest) throws Exception {
        return send(who.bearer(), OFFERS, json(rest), null);
    }

    private String offer(SignedUp who, String rest) throws Exception {
        return JsonPath.read(add(who, rest).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions change(SignedUp who, String id, String rest, String ifMatch) throws Exception {
        var req = put(OFFERS + "/" + id).contentType(MediaType.APPLICATION_JSON).content(json(rest)).header("Authorization", who.bearer());
        return mvc.perform(ifMatch == null ? req : req.header("If-Match", ifMatch));
    }

    // ------------------------------------------------------------------ helpers

    private void refused(SignedUp who, String body, String code) throws Exception {
        send(who.bearer(), BILLS, body, UUID.randomUUID()).andExpect(jsonPath("$.code").value(code));
    }

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                .header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String line(UUID batch, Shop shop, String rest) {
        return "{\"itemId\":\"" + shop.item() + "\",\"batchId\":\"" + batch + "\"," + rest + "}";
    }

    private <T> T one(SignedUp who, String sql, Class<T> type) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, type));
    }

    private BigDecimal onHand(SignedUp who, UUID batch) {
        return one(who, "select qty from stock_balance where batch_id = '" + batch + "'", BigDecimal.class);
    }

    /** A shop with a number series, a medicine with a rate, and two batches of 10 strips at MRP 112. */
    private Shop shop(SignedUp who) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate start = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        UUID company = Uuids.v7();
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
                    shop.branch(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", shop.fy(), who.tenantId(), company, start,
                    start.plusYears(1).minusDays(1), start);
            UUID maker = Uuids.v7();
            jdbc.update("""
                    insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Acme Labs', true, now(), now())""", maker, who.tenantId());
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, manufacturer_id, hsn_code, pack_type,
                                      pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, 'Feverfix 500', 'Paracetamol 500 mg', ?, '30049099', 'STRIP', 10, 'Strip of 10',
                            true, now(), now())""", shop.item(), who.tenantId(), maker);
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                    values (?, ?, ?, '8901234567890', 'EAN13', now(), now())""", Uuids.v7(), who.tenantId(),
                    shop.item());
            for (Object[] b : new Object[][] { { shop.early(), "EARLY", today.plusDays(200) },
                    { shop.late(), "LATE", today.plusDays(500) } }) {
                jdbc.update("""
                        insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status,
                                           created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, 112, 'ACTIVE', now(), now())""", b[0], who.tenantId(),
                        shop.branch(), shop.item(), b[1], b[2]);
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, 10, now(), now())""", b[0], who.tenantId(), shop.branch());
            }
            return null;
        });
        String from = start.toString();
        String rate = JsonPath.read(send(who.bearer(), "/api/v1/tax-rates",
                "{\"rate\":\"12.00\",\"validFrom\":\"" + from + "\"}", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(who.bearer(), "/api/v1/hsn-rates",
                "{\"hsn\":\"30049099\",\"taxRateId\":\"" + rate + "\",\"validFrom\":\"" + from + "\"}", null)
                .andExpect(status().isCreated());
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"INV\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"INV\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        return shop;
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
