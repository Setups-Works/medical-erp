package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/**
 * Counter billing (/sales/pos): search, FEFO, price, post, stock, payments, discount and permission rules, replay and
 * tenant isolation. Synthetic data only.
 */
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
class PosBillIntegrationTest {

    private static final String ITEMS = "/api/v1/pos/items";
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

    /** R-14 / R-53: a firm that may not collect GST bills the MRP as it is, on a bill of supply; a regular firm is unaffected. */
    @Test
    void aFirmThatMayNotCollectGstBillsNone() throws Exception {
        for (String type : new String[] { "COMPOSITION", "UNREGISTERED" }) {
            SignedUp owner = CrossTenantSupport.signUp(mvc, "pos-" + type.substring(0, 5).toLowerCase(java.util.Locale.ROOT), "pos-terms");
            Shop shop = shop(owner);
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update company set registration_type = ?", type));
            get(owner.bearer(), ITEMS + "?q=paracet").andExpect(status().isOk()).andExpect(jsonPath("$.items[0].gstRate").value("0"));
            String bill = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}";
            String id = JsonPath.read(send(owner.bearer(), BILLS, bill, UUID.randomUUID()).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.grandTotal").value("224.00")).andReturn().getResponse().getContentAsString(), "$.id");
            assertThat(one(owner, "select taxable_total from sales_invoice", BigDecimal.class)).isEqualByComparingTo("224");
            assertThat(one(owner, "select cgst_total + sgst_total + igst_total + cess_total from sales_invoice", BigDecimal.class)).isEqualByComparingTo("0");
            assertThat(one(owner, "select gst_rate from sales_line", BigDecimal.class)).isEqualByComparingTo("0");
            assertThat(one(owner, "select bill_of_supply from sales_invoice", Boolean.class)).isTrue();
            boolean composition = type.equals("COMPOSITION");
            assertThat(one(owner, "select composition_scheme from sales_invoice", Boolean.class)).isEqualTo(composition);
            get(owner.bearer(), "/api/v1/sales/invoices/" + id + "/print").andExpect(status().isOk())
                    .andExpect(jsonPath("$.invoice.billOfSupply").value(true))
                    .andExpect(jsonPath("$.letterhead.billStatement").value(composition
                            ? org.hamcrest.Matchers.containsString("not eligible to collect tax") : org.hamcrest.Matchers.nullValue()));
        }
    }

    @Test
    void billsFromTheEarliestBatchOnceAndReducesStock() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posowna", "pos-terms");
        Shop shop = shop(owner);

        // Search: by manufacturer and by salt, batches first expiry first.
        for (String q : new String[] { "acme", "paracet", "8901234567890" }) {
            get(owner.bearer(), ITEMS + "?q=" + q).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].id").value(shop.item().toString()))
                    .andExpect(jsonPath("$.items[0].batches[0].batchNo").value("EARLY"))
                    .andExpect(jsonPath("$.items[0].batches[1].batchNo").value("LATE"))
                    .andExpect(jsonPath("$.items[0].gstRate").value("12"));
        }
        get(owner.bearer(), ITEMS + "?q=a").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_POS_SEARCH_TOO_SHORT"));

        // Two strips of MRP 112 with 12% GST inside: taxable 200, GST 24.
        String two = line(shop.early(), shop, "\"qty\":\"2\"");
        send(owner.bearer(), QUOTE, "{\"lines\":[" + two + "]}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.grandTotal").value("224.00"))
                .andExpect(jsonPath("$.totals.taxable").value("200.00"))
                .andExpect(jsonPath("$.totals.cgst").value("12.00"))
                .andExpect(jsonPath("$.totals.sgst").value("12.00"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("10");

        String body = "{\"customerName\":\"Walk in\",\"lines\":[" + two + "],\"payments\":["
                + "{\"tender\":\"UPI\",\"amount\":\"100\",\"reference\":\"REF1\"},{\"tender\":\"CASH\",\"amount\":\"200\"}]}";
        UUID key = UUID.randomUUID();
        String posted = send(owner.bearer(), BILLS, body, key).andExpect(status().isCreated())
                .andExpect(jsonPath("$.grandTotal").value("224.00")).andExpect(jsonPath("$.changeDue").value("76.00"))
                .andExpect(jsonPath("$.paymentLabel").value("Cash + UPI"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(posted, "$.id");
        // A replay returns the same bill and takes no more stock.
        send(owner.bearer(), BILLS, body, key).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.replayed").value(true));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("8");
        assertThat(one(owner, "select count(*) from sales_invoice", Long.class)).isEqualTo(1);
        assertThat(one(owner, "select sum(qty_change) from inventory_movement where movement_type = 'SALE'",
                BigDecimal.class)).isEqualByComparingTo("-2");
        assertThat(one(owner, "select sum(amount) from sales_payment", BigDecimal.class)).isEqualByComparingTo("224");
        // ACC-04: the bill is one voucher, posted once: cash net of change, UPI to clearing, sales and tax credited.
        assertThat(one(owner, "select count(*) from voucher where source_type = 'SALES_INVOICE'", Long.class)).isEqualTo(1);
        assertThat(one(owner, "select total from voucher where source_type = 'SALES_INVOICE'", BigDecimal.class))
                .isEqualByComparingTo("224");
        get(owner.bearer(), "/api/v1/dashboard/finance").andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[?(@.key == 'CASH')].value").value("124.00"))
                .andExpect(jsonPath("$.tiles[?(@.key == 'BANK')].value").value("100.00"));
        // DSH-02: the retail dashboard reads the same bill; the change given back is not a collection.
        get(owner.bearer(), "/api/v1/dashboard/retail").andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[0].value").value("224.00"))
                .andExpect(jsonPath("$.tiles[1].value").value("1"))
                .andExpect(jsonPath("$.tiles[2].value").value("224.00"))
                .andExpect(jsonPath("$.tiles[2].parts[0].label").value("Cash"))
                .andExpect(jsonPath("$.tiles[2].parts[0].value").value("124.00"))
                .andExpect(jsonPath("$.tiles[2].parts[1].value").value("100.00"))
                .andExpect(jsonPath("$.tiles[3].value").value("0.00"))
                .andExpect(jsonPath("$.tiles[4].parts[0].value").value("224.00"));
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "posownx", "pos-terms");
        get(stranger.bearer(), "/api/v1/dashboard/retail").andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[0].value").value("0.00"))
                .andExpect(jsonPath("$.tiles[4].parts.length()").value(0));
        assertThat(one(owner, "select count(*) from audit_log where entity_type = 'SALES_INVOICE'", Long.class))
                .isEqualTo(1);
    }

    @Test
    void aBillRecordsThePharmacistWhoDispensedIt() throws Exception {
        SignedUp who = CrossTenantSupport.signUp(mvc, "pospharm", "pos-terms");
        Shop shop = shop(who);
        String pharmacists = "/api/v1/pharmacists";
        UUID me = who.userId();
        String form = "{\"name\":\"%s\",\"regNo\":\"%s\",\"councilState\":\"33\"%s}";
        send(who.bearer(), pharmacists, form.formatted("Test Mine", "TNPC 1", ",\"userId\":\"" + me + "\""), UUID.randomUUID())
                .andExpect(status().isCreated()).andExpect(jsonPath("$.mine").value(true));
        // One login is one pharmacist, and only a person of this business can be linked.
        send(who.bearer(), pharmacists, form.formatted("Test Two", "TNPC 2", ",\"userId\":\"" + me + "\""), UUID.randomUUID())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_LOGIN_TAKEN"));
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "pospharmx", "pos-terms");
        UUID outsider = stranger.userId();
        send(who.bearer(), pharmacists, form.formatted("Test Two", "TNPC 2", ",\"userId\":\"" + outsider + "\""), UUID.randomUUID())
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_LOGIN_UNKNOWN"));
        send(who.bearer(), pharmacists, form.formatted("Test Other", "TNPC 3", ""), UUID.randomUUID()).andExpect(status().isCreated());
        UUID other = one(who, "select id from pharmacist where name = 'Test Other'", UUID.class);
        get(who.bearer(), "/api/v1/pos/options").andExpect(jsonPath("$.pharmacists.length()").value(2))
                .andExpect(jsonPath("$.myPharmacistId").isNotEmpty());

        String line = line(shop.early(), shop, "\"qty\":\"1\"");
        String bill = "{\"branchId\":\"" + shop.branch() + "\",\"lines\":[" + line + "],\"payments\":PAY%s}";
        String total = com.jayway.jsonpath.JsonPath.read(send(who.bearer(), QUOTE, bill.replace("PAY", "[]").formatted(""), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.totals.grandTotal");
        String paid = bill.replace("PAY", "[{\"tender\":\"CASH\",\"amount\":\"" + total + "\"}]");
        send(who.bearer(), BILLS, paid.formatted(""), UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(one(who, "select pharmacist_name || ' ' || pharmacist_reg_no from sales_invoice", String.class)).isEqualTo("Test Mine TNPC 1");
        send(who.bearer(), BILLS, paid.formatted(",\"pharmacistId\":\"" + other + "\""), UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(one(who, "select count(*) from sales_invoice where pharmacist_name = 'Test Other'", Integer.class)).isEqualTo(1);

        // Another business's pharmacist is refused.
        send(stranger.bearer(), pharmacists, form.formatted("Test Far", "TNPC 9", ""), UUID.randomUUID()).andExpect(status().isCreated());
        UUID far = one(stranger, "select id from pharmacist where name = 'Test Far'", UUID.class);
        refused(who, paid.formatted(",\"pharmacistId\":\"" + far + "\""), "SALES_PHARMACIST_INVALID");
    }

    @Test
    void looseSaleTakesAPartOfAPack() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posloose", "pos-terms");
        Shop shop = shop(owner);
        // 5 of 10 tablets of a strip priced 112: 56.00.
        send(owner.bearer(), BILLS, "{\"lines\":[" + line(shop.early(), shop, "\"looseQty\":\"5\"")
                + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"56\"}]}", UUID.randomUUID())
                .andExpect(status().isCreated()).andExpect(jsonPath("$.grandTotal").value("56.00"));
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("9.5");
    }

    /** MOB-06: a phone without an offline copy is told what it must not keep to send later, and how to reach a printer. */
    @Test
    void aQuoteNamesWhatOnlyTheServerCanCheckAndTheOptionsCarryThePrinterSettings() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posquick", "pos-terms");
        Shop shop = shop(owner);
        String bill = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "]}";

        send(owner.bearer(), QUOTE, bill, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.onlineOnlyItemIds.length()").value(0));
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update item set rx_required = true where id = ?", shop.item()));
        send(owner.bearer(), QUOTE, bill, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.onlineOnlyItemIds[0]").value(shop.item().toString()));

        get(owner.bearer(), "/api/v1/pos/options").andExpect(status().isOk())
                .andExpect(jsonPath("$.bluetoothPrinter.services[0]").value("000018f0-0000-1000-8000-00805f9b34fb"))
                .andExpect(jsonPath("$.bluetoothPrinter.columns[0]").value(32));
    }

    @Test
    void linksThePrescriptionItWasBilledFrom() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posrx", "pos-terms");
        Shop shop = shop(owner);
        String captured = send(owner.bearer(), "/api/v1/prescriptions", "{\"branchId\":\"" + shop.branch()
                + "\",\"schedule\":\"H\",\"rxNumber\":\"RX-SYN-1\",\"patientName\":\"Synthetic Patient\"}",
                UUID.randomUUID()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID prescription = UUID.fromString(com.jayway.jsonpath.JsonPath.read(captured, "$.id"));

        send(owner.bearer(), BILLS, "{\"prescriptionId\":\"" + prescription + "\",\"lines\":["
                + line(shop.early(), shop, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}",
                UUID.randomUUID()).andExpect(status().isCreated());

        assertThat(one(owner, "select count(*) from prescription p join sales_invoice i on i.id = p.invoice_id "
                + "where p.id = '" + prescription + "' and p.invoice_number_snapshot = i.doc_no", Long.class)).isOne();
    }

    @Test
    void refusesWhatTheRulesRefuse() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posrules", "pos-terms");
        Shop shop = shop(owner);
        String pay = "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"9000\"}]}";

        // A later batch without a reason (INV-18), more than in stock, and a payment that is too small.
        refused(owner, "{\"lines\":[" + line(shop.late(), shop, "\"qty\":\"1\"") + pay, "SALES_POS_FEFO_REASON_REQUIRED");
        refused(owner, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"11\"") + pay, "INVENTORY_STOCK_SHORT");
        refused(owner, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"")
                + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"5\"}]}", "SALES_POS_UNDERPAID");
        refused(owner, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"")
                + "],\"payments\":[{\"tender\":\"CARD\",\"amount\":\"200\"}]}", "SALES_POS_OVERPAID");
        refused(owner, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"")
                + "],\"payments\":[{\"tender\":\"CREDIT\",\"amount\":\"112\"}]}", "SALES_POS_CREDIT_NEEDS_CUSTOMER");
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("10");
        assertThat(one(owner, "select count(*) from sales_invoice", Long.class)).isZero();

        // With a reason the later batch is sold and the reason is kept.
        send(owner.bearer(), BILLS, "{\"lines\":["
                + line(shop.late(), shop, "\"qty\":\"1\",\"fefoReason\":\"Customer asked\"") + pay, UUID.randomUUID())
                .andExpect(status().isCreated());
        assertThat(one(owner, "select fefo_override_reason from sales_line", String.class)).isEqualTo("Customer asked");

        // The business's highest discount applies.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at)
                values (?, 'pricing.max_discount_percent', '10', now())
                on conflict (tenant_id, key) do update set value = '10'""", owner.tenantId()));
        refused(owner, "{\"billDiscountPct\":\"15\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + pay,
                "SALES_POS_DISCOUNT_ABOVE_LIMIT");
        send(owner.bearer(), QUOTE, "{\"billDiscountPct\":\"10\",\"lines\":["
                + line(shop.early(), shop, "\"qty\":\"1\"") + "]}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.billDiscount").value("11.20"))
                .andExpect(jsonPath("$.totals.itemDiscount").value("0.00"));
    }

    /** POS-21 / PLT-19: a manager's approval lifts the discount limit for that one bill, up to the percent approved. */
    @Test
    void aManagersApprovalLiftsTheDiscountLimitForThatBillOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posappr", "pos-terms");
        Shop shop = shop(owner);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at)
                values (?, 'pricing.max_discount_percent', '10', now())
                on conflict (tenant_id, key) do update set value = '10'""", owner.tenantId()));
        String pay = "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"9000\"}]}";
        String bill15 = "{\"billDiscountPct\":\"15\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + pay;
        String bill20 = bill15.replace("\"15\"", "\"20\"");
        String cashier = staff(owner, "BILLING_OPERATOR");
        UUID key = UUID.randomUUID();
        String ask = "/api/v1/approvals/discount";

        send(owner.bearer(), BILLS, bill15, key).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_POS_DISCOUNT_ABOVE_LIMIT"));
        send(cashier, ask, "{\"billKey\":\"" + key + "\",\"percent\":\"0\"}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("APPROVAL_DISCOUNT_INVALID"));
        String asked = send(cashier, ask, "{\"billKey\":\"" + key + "\",\"percent\":\"15\",\"note\":\"Regular customer\"}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.type").value("DISCOUNT")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(asked, "$.id");
        send(cashier, ask, "{\"billKey\":\"" + key + "\",\"percent\":\"12\"}", null).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));   // asking again returns it
        send(cashier, ask, "{\"billKey\":\"" + key + "\",\"percent\":\"18\"}", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_DISCOUNT_EXISTS"));
        // Not approved yet: still refused, in the quote too. The counter person sees only their own requests and can't decide.
        send(owner.bearer(), BILLS, bill15, key).andExpect(status().isUnprocessableEntity());
        send(owner.bearer(), QUOTE + "?approvalKey=" + key, bill15, null).andExpect(status().isUnprocessableEntity());
        get(cashier, "/api/v1/approvals?type=DISCOUNT").andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(post("/api/v1/approvals/" + id + "/approve").header("Authorization", cashier).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"ok\"}")).andExpect(status().isForbidden());
        // The manager approves; that bill (and only up to 15%) goes through.
        mvc.perform(post("/api/v1/approvals/" + id + "/approve").header("Authorization", owner.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Regular customer\"}")).andExpect(status().isOk());
        send(owner.bearer(), QUOTE + "?approvalKey=" + key, bill15, null).andExpect(status().isOk());
        send(owner.bearer(), BILLS, bill20, key).andExpect(status().isUnprocessableEntity());
        send(owner.bearer(), BILLS, bill15, UUID.randomUUID()).andExpect(status().isUnprocessableEntity());      // another bill, no approval
        send(owner.bearer(), BILLS, bill15, key).andExpect(status().isCreated());
        // Another business never sees the request.
        SignedUp other = CrossTenantSupport.signUp(mvc, "posappr2", "pos-terms");
        get(other.bearer(), "/api/v1/approvals/" + id).andExpect(status().isNotFound());
    }

    /** CAT-26: a bundle is found at the counter, adding it adds one line per component and stock comes off the components. */
    @Test
    void aBundleIsFoundAtTheCounterAndSellingItTakesStockFromItsComponents() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posbundle", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "posbundle2", "pos-terms");
        Shop shop = shop(owner);
        Shop theirs = shop(other);
        UUID dressing = Uuids.v7();
        UUID dressingBatch = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, hsn_code, pack_type, pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, 'Dressing Pad', 'Cotton', '30049099', 'STRIP', 1, 'Pad', true, now(), now())""", dressing, owner.tenantId());
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status, created_at, updated_at)
                    values (?, ?, ?, ?, 'DRESS1', current_date + 300, 20, 'ACTIVE', now(), now())""", dressingBatch, owner.tenantId(), shop.branch(), dressing);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 3, now(), now())",
                    dressingBatch, owner.tenantId(), shop.branch());
            return null;
        });
        send(owner.bearer(), "/api/v1/item-bundles", "{\"name\":\"Fever care kit\",\"code\":\"KIT1\",\"active\":true,\"components\":[{\"itemId\":\"" + shop.item()
                + "\",\"qty\":\"2\"},{\"itemId\":\"" + dressing + "\",\"qty\":\"1\"}]}", UUID.randomUUID()).andExpect(status().isCreated());

        String found = get(owner.bearer(), "/api/v1/pos/items?q=fever care&branchId=" + shop.branch()).andExpect(status().isOk())
                .andExpect(jsonPath("$.bundles.length()").value(1)).andExpect(jsonPath("$.bundles[0].name").value("Fever care kit"))
                .andExpect(jsonPath("$.bundles[0].sellable").value(true)).andExpect(jsonPath("$.bundles[0].parts.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(found, "$.bundles[0].parts[0].qty")).isEqualTo("2");
        get(owner.bearer(), "/api/v1/pos/items?q=KIT1&branchId=" + shop.branch()).andExpect(jsonPath("$.bundles[0].barcodeMatch").value(true));
        // Another business never finds it.
        get(other.bearer(), "/api/v1/pos/items?q=fever care&branchId=" + theirs.branch()).andExpect(jsonPath("$.bundles.length()").value(0));

        // The bill carries the components (what the counter adds for a kit): 2 packs of Feverfix and 1 Dressing Pad.
        String lines = "{\"itemId\":\"" + shop.item() + "\",\"batchId\":\"" + shop.early() + "\",\"qty\":\"2\"},"
                + "{\"itemId\":\"" + dressing + "\",\"batchId\":\"" + dressingBatch + "\",\"qty\":\"1\"}";
        send(owner.bearer(), BILLS, "{\"lines\":[" + lines + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"9000\"}]}", UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("8");
        assertThat(onHand(owner, dressingBatch)).isEqualByComparingTo("2");

        // A component with no stock left makes the kit unsellable (not hidden).
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update stock_balance set qty = 0 where batch_id = ?", dressingBatch));
        get(owner.bearer(), "/api/v1/pos/items?q=fever care&branchId=" + shop.branch()).andExpect(jsonPath("$.bundles[0].sellable").value(false));
        // An inactive bundle isn't offered.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update item_bundle set is_active = false"));
        get(owner.bearer(), "/api/v1/pos/items?q=fever care&branchId=" + shop.branch()).andExpect(jsonPath("$.bundles.length()").value(0));
    }

    @Test
    void anotherBusinessAndAPersonWithoutThePermissionAreRefused() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posiso", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "posother", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        String body = "{\"branchId\":\"" + shop.branch() + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"")
                + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}";

        send(other.bearer(), "/api/v1/pos/quote", body, null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_POS_BRANCH_NOT_FOUND"));
        send(other.bearer(), "/api/v1/pos/bills", body, UUID.randomUUID()).andExpect(status().isNotFound());
        // Without the branch: the other business's own shop, where this batch does not exist.
        send(other.bearer(), BILLS, body.replace("\"branchId\":\"" + shop.branch() + "\",", ""), UUID.randomUUID())
                .andExpect(status().isNotFound());
        get(other.bearer(), "/api/v1/pos/items?q=acme&branchId=" + shop.branch()).andExpect(status().isNotFound());
        get(other.bearer(), "/api/v1/pos/options").andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(1));

        String accountant = staff(owner, "ACCOUNTANT");
        get(accountant, "/api/v1/pos/options").andExpect(status().isForbidden());
        send(accountant, BILLS, body, UUID.randomUUID()).andExpect(status().isForbidden());
    }

    @Test
    void aCustomersLastBillAndRatesAndSubstitutesBelongToOneBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "poslast", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "poslastother", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        String customer = JsonPath.read(send(owner.bearer(), "/api/v1/customers", """
                {"name":"Repeat Retail","kind":"RETAILER","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","mobile":"9876500011"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}],
                 "licences":[{"kind":"FSSAI","number":"12345678901234","validTo":"2030-03-31"}]}""", null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String lastBill = "/api/v1/pos/customers/" + customer + "/last-bill";
        String lastRates = "/api/v1/pos/customers/" + customer + "/last-rates?itemId=" + shop.item();
        get(owner.bearer(), lastBill).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(0));

        send(owner.bearer(), BILLS, "{\"partyId\":\"" + customer + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"")
                + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}", UUID.randomUUID())
                .andExpect(status().isCreated());
        get(owner.bearer(), lastBill).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].qty").value("2"))
                .andExpect(jsonPath("$.lines[0].item.batches[0].batchNo").value("EARLY"));
        get(owner.bearer(), lastRates).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].rate").value("112.00"));
        get(owner.bearer(), ITEMS + "/" + shop.item() + "/substitutes").andExpect(status().isOk());

        get(other.bearer(), lastBill).andExpect(status().isNotFound());
        get(other.bearer(), lastRates).andExpect(status().isNotFound());
        get(other.bearer(), ITEMS + "/" + shop.item() + "/substitutes").andExpect(status().isNotFound());
    }

    @Test
    void aWalkInsDetailsAreKeptOnTheBillOnlyWithConsent() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "poswalk", "pos-terms");
        Shop shop = shop(owner);
        String body = "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}],"
                + "\"walkIn\":{\"mobile\":\"9876500022\",\"age\":40,\"gender\":\"FEMALE\",\"consent\":";
        refused(owner, body + "false}}", "SALES_POS_WALKIN_CONSENT_REQUIRED");
        send(owner.bearer(), BILLS, body + "true}}", UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(one(owner, "select walkin_mobile from sales_invoice", String.class)).isEqualTo("9876500022");
        get(owner.bearer(), "/api/v1/sales/invoices?q=9876500022").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    /** CAT-12: the counter leaves a recalled batch out, sells the next one, and says why a banned medicine can't be sold. */
    @Test
    void theCounterNeverSellsWhatIsOnTheBannedAndRecalledList() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "posbanned", "pos-terms");
        Shop shop = shop(owner);
        listed(owner, "RECALLED", shop.item(), ",\"batchNo\":\"early\"");
        get(owner.bearer(), ITEMS + "?q=paracet").andExpect(status().isOk()).andExpect(jsonPath("$.items[0].batches.length()").value(1))
                .andExpect(jsonPath("$.items[0].batches[0].batchNo").value("LATE")).andExpect(jsonPath("$.items[0].blockedReason").isEmpty());
        refused(owner, "{\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}", "SALES_POS_BATCH_NOT_SELLABLE");
        send(owner.bearer(), BILLS, "{\"lines\":[" + line(shop.late(), shop, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}", UUID.randomUUID())
                .andExpect(status().isCreated());

        listed(owner, "BANNED", shop.item(), "");
        get(owner.bearer(), ITEMS + "?q=paracet").andExpect(jsonPath("$.items[0].batches.length()").value(0))
                .andExpect(jsonPath("$.items[0].blockedReason").value(org.hamcrest.Matchers.containsString("is banned (notice TEST BANNED)")));
        refused(owner, "{\"lines\":[" + line(shop.late(), shop, "\"qty\":\"1\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"112\"}]}", "SALES_POS_BATCH_NOT_SELLABLE");
        assertThat(onHand(owner, shop.early())).isEqualByComparingTo("10");
        assertThat(onHand(owner, shop.late())).isEqualByComparingTo("9");
    }

    private void listed(SignedUp who, String kind, UUID item, String extra) throws Exception {
        send(who.bearer(), "/api/v1/compliance/banned-drugs", "{\"kind\":\"" + kind + "\",\"title\":\"Test notice\",\"itemId\":\"" + item
                + "\",\"referenceNo\":\"TEST " + kind + "\",\"notifiedOn\":\"2026-01-05\"" + extra + "}", null).andExpect(status().isCreated());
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
