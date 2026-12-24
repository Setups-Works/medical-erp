package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Failure;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.MedicineLookupException;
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
 * The rest of the counter (Hub #1298): typing mistakes, doctor, services, lower-price switches, near-expiry discount,
 * safety warnings, patient name, repeat walk-ins, unknown barcodes and the place of supply. Synthetic data only.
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
class PosCounterIntegrationTest {

    private static final String POS = "/api/v1/pos";
    private static final String ITEMS = POS + "/items";
    private static final String QUOTE = POS + "/quote";
    private static final String BILLS = POS + "/bills";
    private static final String SERVICES = "/api/v1/service-items";
    private static final String CASH = "\"payments\":[{\"tender\":\"CASH\",\"amount\":\"9000\"}]";
    private static final String CHECK = "{\"name\":\"Sugar check\",\"sacCode\":\"999316\",\"rate\":\"59.00\",\"gstRate\":\"18\",\"gstExempt\":false,\"active\":true}";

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

    @MockitoBean
    MedicineReference medicineReference;

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    /** POS-02: a typing mistake finds look-alikes, marked so the screen makes the person choose; digits never do. */
    @Test
    void aTypingMistakeFindsNamesThatLookAlike() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrfuzzy", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrfuzzy2", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        get(owner.bearer(), ITEMS + "?q=feverfx").andExpect(status().isOk()).andExpect(jsonPath("$.similar").value(true))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(shop.item().toString()));
        get(owner.bearer(), ITEMS + "?q=feverfix").andExpect(jsonPath("$.similar").value(false));
        get(owner.bearer(), ITEMS + "?q=8901234567899").andExpect(jsonPath("$.items.length()").value(0));
    }

    /** POS-05, POS-26, INV-18: doctor and service are kept on the bill, the service takes no stock, the reason is on the movement. */
    @Test
    void aBillKeepsItsDoctorAndServicesAndTheReasonOfAPassedOverBatch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrsvc", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrsvc2", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        String cashier = staff(owner, "BILLING_OPERATOR");
        send(cashier, SERVICES, CHECK, null).andExpect(status().isForbidden());
        send(owner.bearer(), SERVICES, CHECK.replace("999316", "300490"), null).andExpect(status().isBadRequest());
        String service = JsonPath.read(send(owner.bearer(), SERVICES, CHECK, null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        send(owner.bearer(), SERVICES, CHECK.replace("Sugar", "SUGAR"), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SALES_SERVICE_NAME_TAKEN"));
        get(cashier, SERVICES).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("Sugar check"));
        get(other.bearer(), SERVICES).andExpect(jsonPath("$.items.length()").value(0));
        change(other.bearer(), service, CHECK, 0).andExpect(status().isNotFound());

        String doctor = JsonPath.read(send(owner.bearer(), "/api/v1/doctors", "{\"name\":\"Dr Synthetic\",\"active\":true}", null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        get(cashier, POS + "/doctors?q=synth").andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("Dr Synthetic"));
        get(other.bearer(), POS + "/doctors?q=synth").andExpect(jsonPath("$.items.length()").value(0));

        String extra = ",\"doctorId\":\"" + doctor + "\",\"services\":[{\"serviceId\":\"" + service + "\",\"qty\":\"2\"}],";
        String lines = "{\"lines\":[" + line(shop.late(), shop, "\"qty\":\"1\",\"fefoReason\":\"Customer asked\"") + "]";
        // 112 with 12% inside + 2 x 59 with 18% inside: taxable 100 + 100.
        send(owner.bearer(), QUOTE, lines + extra + CASH + "}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.services").value("118.00")).andExpect(jsonPath("$.totals.taxable").value("200.00"))
                .andExpect(jsonPath("$.totals.grandTotal").value("230.00")).andExpect(jsonPath("$.services[0].gst").value("18.00"));
        String bill = JsonPath.read(send(owner.bearer(), BILLS, lines + extra + CASH + "}", UUID.randomUUID()).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(one(owner, "select reason from inventory_movement where movement_type = 'SALE'", String.class)).isEqualTo("Customer asked");
        assertThat(one(owner, "select count(*) from inventory_movement where movement_type = 'SALE'", Long.class)).isOne();
        assertThat(one(owner, "select total from voucher where source_type = 'SALES_INVOICE'", BigDecimal.class)).isEqualByComparingTo("230");
        get(owner.bearer(), "/api/v1/sales/invoices/" + bill).andExpect(status().isOk())
                .andExpect(jsonPath("$.counter.doctorName").value("Dr Synthetic")).andExpect(jsonPath("$.counter.services[0].sacCode").value("999316"))
                .andExpect(jsonPath("$.counter.servicesTotal").value("118.0000"));
        // The printed tax summary has the service's 18% row beside the medicine's 12% row.
        get(owner.bearer(), "/api/v1/sales/invoices/" + bill + "/print").andExpect(status().isOk())
                .andExpect(jsonPath("$.taxSummary.length()").value(2)).andExpect(jsonPath("$.taxSummary[1].gstRate").value("18.00"))
                .andExpect(jsonPath("$.taxSummary[1].taxable").value("100.0000"));
        get(other.bearer(), "/api/v1/sales/invoices/" + bill).andExpect(status().isNotFound());

        // A bill of services only; another business can use neither the service nor the doctor.
        String only = "{\"lines\":[],\"services\":[{\"serviceId\":\"" + service + "\",\"qty\":\"1\"}]," + CASH + "}";
        send(other.bearer(), BILLS, only, UUID.randomUUID()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_POS_SERVICE_NOT_FOUND"));
        send(owner.bearer(), BILLS, only, UUID.randomUUID()).andExpect(status().isCreated()).andExpect(jsonPath("$.grandTotal").value("59.00"));
        send(owner.bearer(), BILLS, "{\"lines\":[]," + CASH + "}", UUID.randomUUID()).andExpect(status().isBadRequest());
        // Switched off: the bills keep it, the counter no longer offers or accepts it.
        change(owner.bearer(), service, CHECK.replace("\"active\":true", "\"active\":false"), 0).andExpect(status().isOk());
        change(owner.bearer(), service, CHECK, 0).andExpect(status().isConflict());
        get(owner.bearer(), SERVICES).andExpect(jsonPath("$.items.length()").value(0));
        get(owner.bearer(), SERVICES + "?active=false").andExpect(jsonPath("$.items.length()").value(1));
        send(owner.bearer(), BILLS, only, UUID.randomUUID()).andExpect(status().isNotFound());
        assertThat(one(owner, "select count(*) from audit_log where entity_type = 'SERVICE_ITEM'", Long.class)).isEqualTo(2);
    }

    /** POS-23, POS-24: a cheaper medicine with the same salts is offered, billed and remembered; never for a prescription medicine. */
    @Test
    void aLineSwitchesToALowerPriceMedicineWithTheSameSalts() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrconv", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrconv2", "pos-terms");
        Shop shop = shop(owner);
        Shop theirs = shop(other);
        UUID cheap = medicine(owner, shop, "Feverplain 500", "Paracetamol 500 mg", 56, 300);
        UUID different = medicine(owner, shop, "Paintest", "Diclofenac 50 mg", 10, 300);
        UUID cheapBatch = batchOf(owner, cheap);
        UUID differentBatch = batchOf(owner, different);
        String ask = "{\"branchId\":\"" + shop.branch() + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "]}";

        send(owner.bearer(), POS + "/conversions", ask, null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].item.id").value(cheap.toString())).andExpect(jsonPath("$.items[0].qty").value("2"))
                .andExpect(jsonPath("$.items[0].saving").value("112.00")).andExpect(jsonPath("$.totalSaving").value("112.00"))
                // 56 with 12% inside is 50; it cost 40: 20%.
                .andExpect(jsonPath("$.items[0].marginPct").value("20"));
        send(staff(owner, "BILLING_OPERATOR"), POS + "/conversions", ask, null).andExpect(status().isForbidden());
        send(other.bearer(), POS + "/conversions", ask, null).andExpect(status().isNotFound());
        send(other.bearer(), POS + "/conversions", ask.replace(shop.branch().toString(), theirs.branch().toString()), null)
                .andExpect(jsonPath("$.items.length()").value(0));
        // The margin is shown to people who may see it.
        String cashier = staff(owner, "BILLING_OPERATOR");
        get(owner.bearer(), ITEMS + "/" + shop.item() + "/substitutes").andExpect(jsonPath("$.items[0].marginPct").value("20"));
        get(cashier, ITEMS + "/" + shop.item() + "/substitutes").andExpect(jsonPath("$.items[0].marginPct").doesNotExist());

        String from = "\"qty\":\"2\",\"convertedFromItemId\":\"" + shop.item() + "\"}],";
        String wrong = "{\"lines\":[{\"itemId\":\"" + different + "\",\"batchId\":\"" + differentBatch + "\"," + from + CASH + "}";
        send(owner.bearer(), BILLS, wrong, UUID.randomUUID()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_POS_CONVERSION_INVALID"));
        String right = "{\"lines\":[{\"itemId\":\"" + cheap + "\",\"batchId\":\"" + cheapBatch + "\"," + from + CASH + "}";
        send(cashier, BILLS, right, UUID.randomUUID()).andExpect(status().isForbidden());
        send(owner.bearer(), BILLS, right, UUID.randomUUID()).andExpect(status().isCreated()).andExpect(jsonPath("$.grandTotal").value("112.00"));
        assertThat(one(owner, "select converted_from_name from sales_line", String.class)).isEqualTo("Feverfix 500");

        run(owner, "update item set rx_required = true, schedule = 'H' where id = '" + shop.item() + "'");
        send(owner.bearer(), POS + "/conversions", ask, null).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.prescriptionOnly[0]").value("Feverfix 500"));
        send(owner.bearer(), QUOTE, right, null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_POS_CONVERSION_PRESCRIPTION"));
    }

    /** MKT-07: off until the owner turns it on; then only the batch close to expiry, held to the person's limit. */
    @Test
    void aBatchCloseToExpirySuggestsADiscount() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrexp", "pos-terms");
        Shop shop = shop(owner);
        run(owner, "update batch set expiry_date = current_date + 40 where id = '" + shop.early() + "'");
        get(owner.bearer(), ITEMS + "?q=feverfix").andExpect(jsonPath("$.items[0].batches[0].suggestedDiscountPct").doesNotExist());
        setting(owner, "pricing.near_expiry_discount_enabled", "true");
        setting(owner, "pricing.near_expiry_discount_percent", "15");
        get(owner.bearer(), ITEMS + "?q=feverfix").andExpect(jsonPath("$.items[0].batches[0].suggestedDiscountPct").value("15"))
                .andExpect(jsonPath("$.items[0].batches[1].suggestedDiscountPct").doesNotExist());
        setting(owner, "pricing.max_discount_percent", "5");
        get(owner.bearer(), ITEMS + "?q=feverfix").andExpect(jsonPath("$.items[0].batches[0].suggestedDiscountPct").value("5"));
    }

    /** CMP-13: an allergy and a repeated salt must be confirmed by a pharmacist or the owner, and it is logged. */
    @Test
    void safetyWarningsAreConfirmedBeforeTheBillIsSaved() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrsafe", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrsafe2", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        UUID cold = medicine(owner, shop, "Coldtest", "Paracetamol 325 mg + Caffeine 30 mg", 50, 300);
        String customer = customer(owner, "9876500022");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/customers/" + customer + "/health")
                .header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"allergies\":\"paracetamol rash\",\"consent\":true}")).andExpect(status().isOk());
        String ask = "{\"partyId\":\"" + customer + "\",\"itemIds\":[\"" + shop.item() + "\",\"" + cold + "\"]}";
        String cashier = staff(owner, "BILLING_OPERATOR");
        String found = send(cashier, POS + "/safety", ask, null).andExpect(status().isOk()).andExpect(jsonPath("$.warnings.length()").value(3))
                .andExpect(jsonPath("$.interactionsChecked").value(false)).andReturn().getResponse().getContentAsString();
        assertThat(found).doesNotContain("rash");
        send(other.bearer(), POS + "/safety", ask, null).andExpect(status().isNotFound());

        List<String> keys = JsonPath.read(found, "$.warnings[*].key");
        String bill = "{\"partyId\":\"" + customer + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + ",{\"itemId\":\"" + cold
                + "\",\"batchId\":\"" + batchOf(owner, cold) + "\",\"qty\":\"1\"}]," + CASH;
        String confirmed = bill + ",\"safetyConfirmed\":[\"" + String.join("\",\"", keys) + "\"]}";
        refused(owner, bill + "}", "SALES_POS_SAFETY_UNCONFIRMED");
        send(cashier, BILLS, confirmed, UUID.randomUUID()).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SALES_POS_SAFETY_PHARMACIST_NEEDED"));
        send(owner.bearer(), BILLS, confirmed, UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(one(owner, "select count(*) from sales_safety_ack", Long.class)).isEqualTo(3);
        assertThat(one(owner, "select count(*) from customer_health_access where purpose = 'DISPENSING'", Long.class)).isPositive();
        assertThat(one(owner, "select count(*) from audit_log where \"after\"::text like '%rash%'", Long.class)).isZero();

        // The business can let whoever bills confirm, or switch it off.
        setting(owner, "compliance.safety_warnings", "BILLER");
        send(cashier, BILLS, confirmed, UUID.randomUUID()).andExpect(status().isCreated());
        setting(owner, "compliance.safety_warnings", "OFF");
        send(cashier, BILLS, bill + "}", UUID.randomUUID()).andExpect(status().isCreated());
        send(cashier, POS + "/safety", ask, null).andExpect(jsonPath("$.warnings.length()").value(0));
    }

    /** POS-30: a register medicine needs the patient's name; walk-in mobiles seen twice are listed until saved. */
    @Test
    void registerMedicinesNeedANameAndRepeatWalkInsAreListed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrwalk", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrwalk2", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        run(owner, "update item set schedule = 'H1' where id = '" + shop.item() + "'");
        run(owner, "insert into schedule_rule (tenant_id, schedule_code, rx_required, register_required, created_at, updated_at) values ('"
                + owner.tenantId() + "', 'H1', false, true, now(), now())");
        String rest = "\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "]," + CASH
                + ",\"walkIn\":{\"mobile\":\"9876500033\",\"consent\":true}}";
        refused(owner, "{" + rest, "SALES_POS_PATIENT_NAME_REQUIRED");
        String named = "{\"customerName\":\"Synthetic Walkin\"," + rest;
        send(owner.bearer(), BILLS, named, UUID.randomUUID()).andExpect(status().isCreated());
        get(owner.bearer(), POS + "/repeat-walk-ins").andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        send(owner.bearer(), BILLS, named, UUID.randomUUID()).andExpect(status().isCreated());
        get(owner.bearer(), POS + "/repeat-walk-ins").andExpect(jsonPath("$.items[0].mobile").value("9876500033"))
                .andExpect(jsonPath("$.items[0].visits").value(2)).andExpect(jsonPath("$.items[0].name").value("Synthetic Walkin"));
        get(other.bearer(), POS + "/repeat-walk-ins").andExpect(jsonPath("$.items.length()").value(0));
        customer(owner, "9876500033");
        get(owner.bearer(), POS + "/repeat-walk-ins").andExpect(jsonPath("$.items.length()").value(0));
    }

    /** GST-01: the shop's own state unless the business bills by the customer's state; the GSTIN and place are kept. */
    @Test
    void aCustomerOfAnotherStateIsBilledIgstOnlyWhenTheBusinessChoseIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrigst", "pos-terms");
        Shop shop = shop(owner);
        String customer = customer(owner, "9876500044");
        String bill = "{\"partyId\":\"" + customer + "\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"1\"") + "]," + CASH + "}";
        send(owner.bearer(), QUOTE, bill, null).andExpect(jsonPath("$.interState").value(false)).andExpect(jsonPath("$.totals.cgst").value("6.00"));
        setting(owner, "billing.counter_place_of_supply", "CUSTOMER_STATE");
        send(owner.bearer(), QUOTE, bill, null).andExpect(jsonPath("$.interState").value(true)).andExpect(jsonPath("$.totals.cgst").value("0.00"))
                .andExpect(jsonPath("$.totals.igst").value("12.00")).andExpect(jsonPath("$.totals.grandTotal").value("112.00"));
        send(owner.bearer(), BILLS, bill, UUID.randomUUID()).andExpect(status().isCreated());
        assertThat(one(owner, "select place_of_supply from sales_invoice", String.class)).isEqualTo("27");
    }

    /** CAT-22: billing goes on whatever the reference does; a switched-off medicine of the business is found first. */
    @Test
    void anUnknownBarcodeNeverStopsBilling() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrcode", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrcode2", "pos-terms");
        Shop shop = shop(owner);
        shop(other);
        when(medicineReference.search(any(), anyInt())).thenThrow(new MedicineLookupException(Failure.UNAVAILABLE, "down"));
        String url = POS + "/unknown-barcode?code=";
        get(owner.bearer(), url + "8909999999999").andExpect(status().isOk()).andExpect(jsonPath("$.referenceAvailable").value(false))
                .andExpect(jsonPath("$.suggestions.length()").value(0));
        get(owner.bearer(), url + "12").andExpect(status().isBadRequest());
        run(owner, "update item set is_active = false where id = '" + shop.item() + "'");
        get(owner.bearer(), url + "8901234567890").andExpect(jsonPath("$.inactiveItemName").value("Feverfix 500"));
        get(other.bearer(), url + "8901234567890").andExpect(jsonPath("$.inactiveItemId").doesNotExist());
    }

    /** CAT-21: with no provider the panel says so; another business's medicine isn't found. */
    @Test
    void theDrugReferencePanelBelongsToOneBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctrdrug", "pos-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "ctrdrug2", "pos-terms");
        Shop shop = shop(owner);
        String url = "/api/v1/items/" + shop.item() + "/drug-reference";
        get(owner.bearer(), url).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.salts[0].salt").value("paracetamol")).andExpect(jsonPath("$.salts[0].usName").value("acetaminophen"));
        get(other.bearer(), url).andExpect(status().isNotFound());
    }

    private ResultActions change(String bearer, String id, String service, int version) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(SERVICES + "/" + id).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + version + ",\"service\":" + service + "}"));
    }

    private void run(SignedUp who, String sql) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql));
    }

    private void setting(SignedUp who, String key, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())
                on conflict (tenant_id, key) do update set value = excluded.value""", who.tenantId(), key, value));
    }

    private UUID batchOf(SignedUp who, UUID item) {
        return one(who, "select id from batch where item_id = '" + item + "'", UUID.class);
    }

    /** A strip of 10 tablets that cost 40, with 10 strips in stock. */
    private UUID medicine(SignedUp who, Shop shop, String name, String composition, int mrp, int days) {
        UUID item = Uuids.v7();
        UUID batch = Uuids.v7();
        run(who, "update item set dosage_form = 'TABLET' where id = '" + shop.item() + "'");
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, dosage_form, hsn_code, pack_type, pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, ?, ?, 'TABLET', '30049099', 'STRIP', 10, 'Strip of 10', true, now(), now())""", item, who.tenantId(), name, composition);
            jdbc.update("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate, status, created_at, updated_at)
                    values (?, ?, ?, ?, 'B1', current_date + ?, ?, 40, 'ACTIVE', now(), now())""", batch, who.tenantId(), shop.branch(), item, days, mrp);
            return jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 10, now(), now())",
                    batch, who.tenantId(), shop.branch());
        });
        return item;
    }

    private String customer(SignedUp who, String mobile) throws Exception {
        return JsonPath.read(send(who.bearer(), "/api/v1/customers", """
                {"name":"Synthetic Customer","kind":"RETAIL","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Synthetic Customer","mobile":"%s"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}], "licences":[]}""".formatted(mobile), null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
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
        run(owner, "insert into user_branch (user_id, tenant_id, branch_id, created_at) select u.id, b.tenant_id, b.id, now() "
                + "from app_user u join branch b on b.tenant_id = u.tenant_id where u.email = '" + email + "'");
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
