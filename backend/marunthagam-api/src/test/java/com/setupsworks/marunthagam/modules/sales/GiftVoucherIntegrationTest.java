package com.setupsworks.marunthagam.modules.sales;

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

/** Gift vouchers and flash sales (/crm/vouchers, CRM-09): selling, paying a bill, refund, extending, closing, the books, the drawer, permissions and tenant isolation. Synthetic data only. */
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
class GiftVoucherIntegrationTest {

    private static final String VOUCHERS = "/api/v1/gift-vouchers";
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
    void aVoucherIsSoldSpentInPartsAndBookedAsMoneyOwed() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "gvsell", "pos-terms");
        Shop shop = shop(o);
        get(o.bearer(), VOUCHERS + "/options").andExpect(status().isOk()).andExpect(jsonPath("$.maxValue").value("10000")).andExpect(jsonPath("$.expiresOn").value(today().plusMonths(12).toString()))
                .andExpect(jsonPath("$.tenders[?(@.code=='CREDIT' || @.code=='VOUCHER')]").isEmpty());
        send(o.bearer(), "/api/v1/sales/cash-shifts", "{\"branchId\":\"" + shop.branch() + "\",\"openingFloat\":\"100\"}", null).andExpect(status().is2xxSuccessful());
        UUID id = Uuids.v7();
        String body = sale(id, "300", "CASH", "");
        String sold = send(o.bearer(), VOUCHERS, body, null).andExpect(status().isCreated()).andExpect(jsonPath("$.state").value("ACTIVE")).andExpect(jsonPath("$.balance").value("300.00"))
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(sold, "$.code");
        assertThat(code).matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}");
        // A repeat is the same voucher, paid for once; other details under the same id are refused.
        send(o.bearer(), VOUCHERS, body, null).andExpect(jsonPath("$.code").value(code));
        send(o.bearer(), VOUCHERS, sale(id, "400", "CASH", ""), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_VOUCHER_ID_USED"));
        assertThat(one(o, "select count(*) from gift_voucher_entry", Long.class)).isEqualTo(1);
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("300");
        assertThat(one(o, "select voucher_type from voucher where source_type = 'GIFT_VOUCHER'", String.class)).isEqualTo("RECEIPT");
        // Selling is not a sale: no invoice, no GST.
        assertThat(one(o, "select count(*) from sales_invoice", Long.class)).isZero();

        check(o.bearer(), code.toLowerCase(java.util.Locale.ROOT), shop.branch()).andExpect(status().isOk()).andExpect(jsonPath("$.balance").value("300.00")).andExpect(jsonPath("$.problem").doesNotExist());
        String two = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "],\"payments\":[%s]}";
        UUID key = UUID.randomUUID();
        String pay = two.formatted("{\"tender\":\"VOUCHER\",\"amount\":\"200\",\"reference\":\"" + code + "\"},{\"tender\":\"CASH\",\"amount\":\"24\"}");
        send(o.bearer(), BILLS, pay, key).andExpect(status().isCreated()).andExpect(jsonPath("$.grandTotal").value("224.00"));
        send(o.bearer(), BILLS, pay, key).andExpect(status().isOk());
        assertThat(one(o, "select balance from gift_voucher", BigDecimal.class)).isEqualByComparingTo("100");
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("100");
        // The bill keeps only the end of the code, and GST is on the bill as usual.
        assertThat(one(o, "select reference from sales_payment where tender = 'VOUCHER'", String.class)).isEqualTo("…" + code.substring(10));
        assertThat(one(o, "select taxable_total from sales_invoice", BigDecimal.class)).isEqualByComparingTo("200");
        get(o.bearer(), VOUCHERS + "/" + id).andExpect(jsonPath("$.entries.length()").value(2)).andExpect(jsonPath("$.entries[1].kind").value("REDEEM")).andExpect(jsonPath("$.entries[1].docNo").isNotEmpty());
        // The drawer: float 100 + voucher 300 + 24 of the bill.
        String shift = one(o, "select id::text from cash_shift", String.class);
        get(o.bearer(), "/api/v1/sales/cash-shifts/" + shift).andExpect(jsonPath("$.voucherCash").value("300.00")).andExpect(jsonPath("$.expectedCash").value("424.00"));

        // More than is left: the whole bill is refused and no stock moves.
        refused(o, two.formatted("{\"tender\":\"VOUCHER\",\"amount\":\"224\",\"reference\":\"" + code + "\"}"), "SALES_VOUCHER_NOT_USABLE");
        refused(o, two.formatted("{\"tender\":\"VOUCHER\",\"amount\":\"224\"}"), "SALES_VOUCHER_CODE_INVALID");
        refused(o, two.formatted("{\"tender\":\"VOUCHER\",\"amount\":\"224\",\"reference\":\"AAAA-BBBB-CCCC\"}"), "SALES_VOUCHER_NOT_USABLE");
        assertThat(one(o, "select qty from stock_balance where batch_id = '" + shop.early() + "'", BigDecimal.class)).isEqualByComparingTo("8");
        // Used once, it is never paid out.
        act(o.bearer(), post(VOUCHERS + "/" + id + "/refund"), "{\"tender\":\"CASH\",\"reason\":\"Changed mind\"}", "\"1\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_VOUCHER_NOT_REFUNDABLE"));
        // Neither the audit trail nor the list shows the code.
        assertThat(one(o, "select count(*) from audit_log where audit_log::text like '%" + code.replace("-", "") + "%' or audit_log::text like '%" + code + "%'", Long.class)).isZero();
        get(o.bearer(), VOUCHERS + "?q=" + code).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].code").doesNotExist()).andExpect(jsonPath("$.outstanding").value("100.00"));
    }

    /** POS-12: a walk-in brings goods back and takes others; only the difference is settled. */
    @Test
    void anExchangedReturnPaysTheNextBillAndWhatIsLeftIsPaidOut() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "gvexch", "pos-terms");
        Shop shop = shop(o);
        for (String type : new String[] { "SR", "CN" }) {
            send(o.bearer(), "/api/v1/number-series", "{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}".formatted(shop.branch(), type, shop.fy(), type), null)
                    .andExpect(status().isCreated());
        }
        send(o.bearer(), BILLS, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}", UUID.randomUUID()).andExpect(status().isCreated());
        String draft = send(o.bearer(), "/api/v1/sales-returns", "{\"salesInvoiceId\":\"%s\",\"reasonCode\":\"DAMAGED\",\"lines\":[{\"salesLineId\":\"%s\",\"qty\":\"2\",\"restockState\":\"SALEABLE\"}]}"
                .formatted(one(o, "select id::text from sales_invoice", String.class), one(o, "select id::text from sales_line", String.class)), null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String url = "/api/v1/sales-returns/" + JsonPath.<String>read(draft, "$.id");
        String posted = act(o.bearer(), post(url + "/post"), "{\"settleMode\":\"EXCHANGE\"}", "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.exchange.balance").value("224.0000")).andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(posted, "$.exchange.code");
        // No money moved: the value is owed to whoever holds the code, and the stock is back.
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("224");
        assertThat(one(o, "select count(*) from voucher where source_type = 'GIFT_VOUCHER'", Long.class)).isZero();
        assertThat(one(o, "select qty from stock_balance where batch_id = '" + shop.early() + "'", BigDecimal.class)).isEqualByComparingTo("10");

        // A bill that costs more: the credit first, the rest in cash.
        send(o.bearer(), BILLS, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"VOUCHER\",\"amount\":\"100\",\"reference\":\"" + code
                + "\"},{\"tender\":\"CASH\",\"amount\":\"12\"}]}", UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("124");
        get(o.bearer(), url).andExpect(jsonPath("$.exchange.balance").value("124.0000")).andExpect(jsonPath("$.exchange.code").value(code));

        // What is left is the customer's own refund, so it is paid out though part was used.
        String voucher = one(o, "select id::text from gift_voucher", String.class);
        get(o.bearer(), VOUCHERS + "/" + voucher).andExpect(jsonPath("$.fromReturn").value(true)).andExpect(jsonPath("$.entries[0].kind").value("RETURN"));
        act(o.bearer(), post(VOUCHERS + "/" + voucher + "/refund"), "{\"tender\":\"CASH\",\"reason\":\"Nothing else needed\"}", "\"1\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CANCELLED"));
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("0");
        assertThat(one(o, "select count(*) from audit_log where audit_log::text like '%" + code + "%' or audit_log::text like '%" + code.replace("-", "") + "%'", Long.class)).isZero();

        // Another business can neither read the return nor spend the code.
        SignedUp other = CrossTenantSupport.signUp(mvc, "gvexch2", "pos-terms");
        Shop theirs = shop(other);
        get(other.bearer(), url).andExpect(status().isNotFound());
        check(other.bearer(), code, theirs.branch()).andExpect(status().isNotFound());
    }

    @Test
    void anUnusedVoucherIsRefundedAndAnExpiredOneIsExtendedOrClosed() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "gvend", "pos-terms");
        Shop shop = shop(o);
        String first = sell(o, "500", "UPI");
        String url = VOUCHERS + "/" + first;
        act(o.bearer(), post(url + "/refund"), "{\"tender\":\"UPI\",\"reason\":\"Changed mind\"}", null).andExpect(status().isPreconditionRequired());
        act(o.bearer(), post(url + "/refund"), "{\"tender\":\"UPI\",\"reason\":\"Changed mind\"}", "\"5\"").andExpect(status().isConflict());
        act(o.bearer(), post(url + "/close"), "", "\"0\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_VOUCHER_NOT_EXPIRED"));
        act(o.bearer(), post(url + "/refund"), "{\"tender\":\"UPI\",\"reason\":\"Changed mind\"}", "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CANCELLED"));
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("0");

        String second = sell(o, "250", "CASH");
        String code = JsonPath.read(get(o.bearer(), VOUCHERS + "/" + second).andReturn().getResponse().getContentAsString(), "$.code");
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update gift_voucher set sold_on = current_date - 40, expires_on = current_date - 10 where id = ?", UUID.fromString(second)));
        check(o.bearer(), code, shop.branch()).andExpect(jsonPath("$.problem").value(org.hamcrest.Matchers.startsWith("This voucher expired on")));
        get(o.bearer(), VOUCHERS + "?state=EXPIRED").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.expiredBalance").value("250.00")).andExpect(jsonPath("$.outstanding").value("0.00"));
        String later = "{\"expiresOn\":\"%s\",\"reason\":\"Customer was ill\"}";
        act(o.bearer(), put(VOUCHERS + "/" + second + "/expiry"), later.formatted(today()), "\"0\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_VOUCHER_EXPIRY_INVALID"));
        act(o.bearer(), put(VOUCHERS + "/" + second + "/expiry"), later.formatted(today().plusDays(30)), "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ACTIVE"));
        TenantContext.callAs(o.tenantId(), o.userId(), () -> jdbc.update("update gift_voucher set expires_on = current_date - 10 where id = ?", UUID.fromString(second)));
        act(o.bearer(), post(VOUCHERS + "/" + second + "/close"), "", "\"1\"").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CLOSED"));
        assertThat(ledger(o, "GIFT_VOUCHERS")).isEqualByComparingTo("0");
        assertThat(ledger(o, "VOUCHERS_EXPIRED")).isEqualByComparingTo("250");
        assertThat(one(o, "select count(*) from audit_log where entity_type = 'GIFT_VOUCHER'", Long.class)).isEqualTo(5);
    }

    @Test
    void wrongInputIsRefused() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "gvbad", "pos-terms");
        shop(o);
        String[][] wrong = { { "0", "CASH", "", "SALES_VOUCHER_VALUE_INVALID" }, { "10001", "CASH", "", "SALES_VOUCHER_VALUE_INVALID" }, { "100", "CREDIT", "", "SALES_VOUCHER_TENDER_INVALID" },
                { "100", "VOUCHER", "", "SALES_VOUCHER_TENDER_INVALID" }, { "100", "CASH", ",\"expiresOn\":\"" + today() + "\"", "SALES_VOUCHER_EXPIRY_INVALID" },
                { "100", "CASH", ",\"partyId\":\"" + UUID.randomUUID() + "\"", "SALES_VOUCHER_CUSTOMER_NOT_FOUND" }, { "100", "CASH", ",\"branchId\":\"" + UUID.randomUUID() + "\"", "SALES_VOUCHER_BRANCH_INVALID" } };
        for (String[] w : wrong) {
            send(o.bearer(), VOUCHERS, sale(Uuids.v7(), w[0], w[1], w[2]), null).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value(w[3]));
        }
        send(o.bearer(), VOUCHERS, sale(Uuids.v7(), "1.234", "CASH", ""), null).andExpect(status().isBadRequest());
        get(o.bearer(), VOUCHERS + "?state=NOPE").andExpect(status().isBadRequest());
        assertThat(one(o, "select count(*) from gift_voucher", Long.class)).isZero();
    }

    @Test
    void onlyThoseAllowedAndOnlyTheirOwnBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "gvmine", "pos-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "gvother", "pos-terms");
        Shop mine = shop(a);
        Shop theirs = shop(b);
        String id = sell(a, "300", "CASH");
        String code = JsonPath.read(get(a.bearer(), VOUCHERS + "/" + id).andReturn().getResponse().getContentAsString(), "$.code");
        get(b.bearer(), VOUCHERS + "/" + id).andExpect(status().isNotFound());
        get(b.bearer(), VOUCHERS).andExpect(jsonPath("$.totalItems").value(0));
        check(b.bearer(), code, theirs.branch()).andExpect(status().isNotFound());
        act(b.bearer(), post(VOUCHERS + "/" + id + "/refund"), "{\"tender\":\"CASH\",\"reason\":\"Not mine\"}", "\"0\"").andExpect(status().isNotFound());
        act(b.bearer(), put(VOUCHERS + "/" + id + "/expiry"), "{\"expiresOn\":\"" + today().plusYears(2) + "\",\"reason\":\"Not mine\"}", "\"0\"").andExpect(status().isNotFound());
        act(b.bearer(), post(VOUCHERS + "/" + id + "/close"), "", "\"0\"").andExpect(status().isNotFound());
        refused(b, "{\"lines\":[" + line(theirs.early(), theirs, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"VOUCHER\",\"amount\":\"112\",\"reference\":\"" + code + "\"}]}", "SALES_VOUCHER_NOT_USABLE");
        // The counter can ask about a code but not list, open or sell vouchers.
        String cashier = staff(a, "BILLING_OPERATOR");
        get(cashier, VOUCHERS).andExpect(status().isForbidden());
        get(cashier, VOUCHERS + "/" + id).andExpect(status().isForbidden());
        send(cashier, VOUCHERS, sale(Uuids.v7(), "100", "CASH", ""), null).andExpect(status().isForbidden());
        mvc.perform(post(VOUCHERS).contentType(MediaType.APPLICATION_JSON).content(sale(Uuids.v7(), "100", "CASH", ""))).andExpect(status().isUnauthorized());
        // Another company of the same business can't take it.
        UUID other = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, is_primary, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, false, 'REGULAR', 'Second Medicals', 'ABCDE1234G', "
                    + "'2 Test Street', '600001', 'Chennai', '33', now(), now())", other, a.tenantId());
            return jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Second shop', 'SEC', false, "
                    + "'2 Test Street', '600001', 'Chennai', '33', now(), now())", other, a.tenantId(), other);
        });
        check(a.bearer(), code, other).andExpect(status().isOk()).andExpect(jsonPath("$.problem").value(org.hamcrest.Matchers.startsWith("This voucher was sold by another company")));
        check(a.bearer(), code, mine.branch()).andExpect(jsonPath("$.problem").doesNotExist());
    }

    @Test
    void theCounterIsRemindedOfACustomersUsableVouchersWithoutTheCode() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "gvremind", "pos-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "gvpeek", "pos-terms");
        Shop mine = shop(a);
        Shop theirs = shop(b);
        UUID party = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Test Customer', now(), now())", party, a.tenantId()));
        UUID id = Uuids.v7();
        String sold = send(a.bearer(), VOUCHERS, sale(id, "300", "CASH", ",\"partyId\":\"" + party + "\""), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(sold, "$.code");
        sell(a, "100", "CASH");
        String url = VOUCHERS + "/usable?partyId=" + party + "&branchId=";
        String cashier = staff(a, "BILLING_OPERATOR");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) select id, tenant_id, ?, now() from app_user where tenant_id = ? and email like '%@staff.test'",
                mine.branch(), a.tenantId()));
        String shown = get(cashier, url + mine.branch()).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].balance").value("300.00"))
                .andExpect(jsonPath("$[0].last4").value(code.substring(10))).andReturn().getResponse().getContentAsString();
        assertThat(shown).doesNotContain(code).doesNotContain(code.replace("-", ""));
        // Another business sees nothing of this customer, at its own branch or at ours.
        get(b.bearer(), url + theirs.branch()).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        get(b.bearer(), url + mine.branch()).andExpect(status().isBadRequest());
        // Expired vouchers aren't offered.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("update gift_voucher set sold_on = current_date - 40, expires_on = current_date - 10 where id = ?", id));
        get(cashier, url + mine.branch()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aFlashSalePricesEachMedicineForOneStretchOfTime() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "gvflash", "pos-terms");
        Shop shop = shop(o);
        String flash = "{\"name\":\"Night sale\",\"kind\":\"FLASH\",\"priority\":1,\"combinable\":%s,\"active\":true,\"validFrom\":\"%s\",\"fromTime\":\"20:00\",\"validTo\":\"%s\",\"toTime\":\"08:00\","
                + "\"targets\":[{\"type\":\"ITEM\",\"id\":\"" + shop.item() + "\",\"price\":\"%s\"}]}";
        String running = flash.formatted("true", today().minusDays(1), today().plusDays(1), "56");
        String id = JsonPath.read(send(o.bearer(), OFFERS, running, null).andExpect(status().isCreated()).andExpect(jsonPath("$.state").value("CURRENT")).andExpect(jsonPath("$.targets[0].price").value("56.00"))
                .andExpect(jsonPath("$.summary").value("Feverfix 500 at ₹56.00")).andReturn().getResponse().getContentAsString(), "$.id");
        String quote = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "]}";
        send(o.bearer(), QUOTE, quote, null).andExpect(jsonPath("$.totals.offerDiscount").value("112.00")).andExpect(jsonPath("$.totals.grandTotal").value("112.00")).andExpect(jsonPath("$.offers[0].offerId").value(id));
        // Other offers come after it, on what is left.
        send(o.bearer(), OFFERS, "{\"name\":\"Ten off\",\"kind\":\"BILL\",\"benefit\":\"PERCENT\",\"value\":\"50\",\"priority\":1,\"combinable\":true,\"active\":true}", null).andExpect(status().isCreated());
        send(o.bearer(), QUOTE, quote, null).andExpect(jsonPath("$.totals.grandTotal").value("56.00"));
        // The two lists stay apart.
        get(o.bearer(), OFFERS + "?flash=true").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].kind").value("FLASH"));
        get(o.bearer(), OFFERS).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].kind").value("BILL"));
        // Over, upcoming, and wrong input.
        send(o.bearer(), OFFERS, flash.formatted("true", today().minusDays(5), today().minusDays(1), "1"), null).andExpect(jsonPath("$.state").value("ENDED"));
        send(o.bearer(), OFFERS, flash.formatted("true", today().plusDays(2), today().plusDays(3), "1"), null).andExpect(jsonPath("$.state").value("UPCOMING"));
        send(o.bearer(), QUOTE, quote, null).andExpect(jsonPath("$.totals.grandTotal").value("56.00"));
        send(o.bearer(), OFFERS, flash.formatted("true", today(), today(), "56"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_OFFER_HOURS_INVALID"));
        send(o.bearer(), OFFERS, running.replace("\"price\":\"56\"", "\"qty\":1"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_OFFER_VALUE_INVALID"));
        send(o.bearer(), OFFERS, running.replaceAll("\"targets\":\\[.*\\]", "\"targets\":[]"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICING_OFFER_TARGETS_INVALID"));
    }

    // ------------------------------------------------------------------ helpers

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    private static String sale(UUID id, String value, String tender, String more) {
        return "{\"id\":\"" + id + "\",\"value\":\"" + value + "\",\"tender\":\"" + tender + "\"" + more + "}";
    }

    private String sell(SignedUp who, String value, String tender) throws Exception {
        UUID id = Uuids.v7();
        send(who.bearer(), VOUCHERS, sale(id, value, tender, ""), null).andExpect(status().isCreated());
        return id.toString();
    }

    private ResultActions check(String bearer, String code, UUID branch) throws Exception {
        return send(bearer, VOUCHERS + "/check", "{\"code\":\"" + code + "\",\"branchId\":\"" + branch + "\"}", null);
    }

    private ResultActions act(String bearer, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String body, String ifMatch) throws Exception {
        req.contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        return mvc.perform(ifMatch == null ? req : req.header("If-Match", ifMatch));
    }

    /** Credit less debit of a system ledger. */
    private BigDecimal ledger(SignedUp who, String systemCode) {
        return one(who, "select coalesce(sum(case e.side when 'CR' then e.amount else -e.amount end), 0) from voucher_entry e join ledger_account l on l.id = e.ledger_id where l.system_code = '" + systemCode + "'", BigDecimal.class);
    }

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
                    values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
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
