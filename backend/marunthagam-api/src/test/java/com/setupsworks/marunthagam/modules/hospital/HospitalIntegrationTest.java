package com.setupsworks.marunthagam.modules.hospital;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Hospital pharmacy and received prescriptions (INT-07, INT-08, INT-09, INT-13, INT-14) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pos-terms",
        "meno.security.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.security.vault.key-id=test"
})
@AutoConfigureMockMvc
class HospitalIntegrationTest {

    private static final String H = "/api/v1/hospital";
    private static final String RX = "/api/v1/eprescriptions";
    private static final String BILLS = "/api/v1/pos/bills";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    @Test
    void anIpBillAddsUpItsWardBillsAndSplitsThemWithThePayerThroughToTheClaim() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "hospa", "pos-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "hospb", "pos-terms");
        Shop shop = shop(a);

        String payer = id(send(a.bearer(), H + "/payers", "{\"name\":\"Star Health\",\"type\":\"TPA\",\"copayPct\":10,\"active\":true}", null).andExpect(status().isCreated()));
        send(a.bearer(), H + "/payers", "{\"name\":\"star health\",\"type\":\"TPA\",\"copayPct\":0,\"active\":true}", null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("HOSPITAL_PAYER_EXISTS"));

        // The hospital system admits and raises an indent with an API key; a replay adds nothing.
        String key = apiKey(a, "hospital.write", "ipbills.read");
        String admit = "{\"branchId\":\"%s\",\"ipNo\":\"IP/100\",\"patient\":{\"name\":\"Ravi Kumar\"},\"ward\":\"W1\",\"payerId\":\"%s\"}".formatted(shop.branch(), payer);
        String admission = id(send(key, H + "/admissions", admit, null).andExpect(status().isCreated()).andExpect(jsonPath("$.source").value("HMIS")).andExpect(jsonPath("$.copayPct").value("10.00")));
        send(key, H + "/admissions", admit, null).andExpect(jsonPath("$.id").value(admission));
        String indent = "{\"refNo\":\"IND-1\",\"lines\":[{\"itemId\":\"%s\",\"itemName\":\"Feverfix 500\",\"qty\":3}]}".formatted(shop.item());
        String indentId = JsonPath.read(body(send(key, H + "/admissions/" + admission + "/indents", indent, null).andExpect(status().isCreated())), "$.indents[0].id");
        send(key, H + "/admissions/" + admission + "/indents", indent, null).andExpect(jsonPath("$.indents.length()").value(1));
        send(key, H + "/admissions/" + admission + "/discharge", "{}", null).andExpect(status().isForbidden());
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject("select count(*) from hospital_admission where encode(patient_cipher, 'escape') like '%Ravi%'", Long.class))).isZero();

        // Two ward bills at the counter, put on the admission: the indent is covered step by step and stock moved once, by the bills.
        String first = bill(a, shop, "2", "224");
        send(a.bearer(), H + "/admissions/" + admission + "/bills", "{\"billNo\":\"%s\",\"indentId\":\"%s\"}".formatted(first, indentId), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.indents[0].status").value("PARTIAL"));
        String second = bill(a, shop, "1", "112");
        send(a.bearer(), H + "/admissions/" + admission + "/bills", "{\"billNo\":\"%s\",\"indentId\":\"%s\"}".formatted(second, indentId), null)
                .andExpect(jsonPath("$.indents[0].status").value("ISSUED")).andExpect(jsonPath("$.statement.net").value("336.00"))
                .andExpect(jsonPath("$.statement.patientShare").value("33.60")).andExpect(jsonPath("$.statement.payerShare").value("302.40"));
        send(a.bearer(), H + "/admissions/" + admission + "/bills", "{\"billNo\":\"NOPE\"}", null).andExpect(jsonPath("$.code").value("HOSPITAL_BILL"));
        send(a.bearer(), H + "/admissions/" + admission + "/cancel", "{}", null).andExpect(jsonPath("$.code").value("HOSPITAL_HAS_BILLS"));
        send(a.bearer(), H + "/admissions/" + admission + "/claim", "{}", null).andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM"));

        send(a.bearer(), H + "/admissions/" + admission + "/discharge", "{}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.admission.status").value("DISCHARGED")).andExpect(jsonPath("$.statement.frozen").value(true));
        read(key, H + "/admissions/" + admission + "/statement").andExpect(status().isOk()).andExpect(jsonPath("$.net").value("336.00")).andExpect(jsonPath("$.patientName").value("Ravi Kumar"));
        send(a.bearer(), H + "/admissions/" + admission + "/indents", indent.replace("IND-1", "IND-2"), null).andExpect(jsonPath("$.code").value("HOSPITAL_CLOSED"));

        String claim = id(send(a.bearer(), H + "/admissions/" + admission + "/claim", "{}", null).andExpect(status().isCreated()).andExpect(jsonPath("$.claimed").value("302.40")));
        change(a, claim, 0, "{\"status\":\"SETTLED\",\"settled\":1}").andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_STATE"));
        change(a, claim, 0, "{\"status\":\"SUBMITTED\",\"claimRef\":\"CL-9\"}").andExpect(status().isOk());
        change(a, claim, 0, "{\"status\":\"APPROVED\",\"approved\":300}").andExpect(status().isConflict());
        change(a, claim, 1, "{\"status\":\"APPROVED\",\"approved\":400}").andExpect(jsonPath("$.code").value("HOSPITAL_CLAIM_AMOUNT"));
        change(a, claim, 1, "{\"status\":\"APPROVED\",\"approved\":300}").andExpect(status().isOk());
        change(a, claim, 2, "{\"status\":\"SETTLED\",\"settled\":300}").andExpect(jsonPath("$.settled").value("300.00"));

        // The other business sees nothing and can change nothing.
        read(b.bearer(), H + "/admissions").andExpect(jsonPath("$.items").isEmpty());
        read(b.bearer(), H + "/admissions/" + admission).andExpect(status().isNotFound());
        read(b.bearer(), H + "/admissions/" + admission + "/statement").andExpect(status().isNotFound());
        read(b.bearer(), H + "/payers").andExpect(jsonPath("$.items").isEmpty());
        read(b.bearer(), H + "/claims").andExpect(jsonPath("$.items").isEmpty());
        send(b.bearer(), H + "/admissions/" + admission + "/bills", "{\"billNo\":\"%s\"}".formatted(first), null).andExpect(status().isNotFound());
        mvc.perform(put(H + "/claims/" + claim).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUBMITTED\"}").header("If-Match", "\"3\"").header("Authorization", b.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(put(H + "/payers/" + payer).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"type\":\"TPA\",\"copayPct\":0,\"active\":true}").header("If-Match", "\"0\"")
                .header("Authorization", b.bearer())).andExpect(status().isNotFound());
    }

    @Test
    void prescriptionsArriveFromProgramsOnceAndAreClosedWithABill() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "hosprxa", "pos-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "hosprxb", "pos-terms");
        Shop shop = shop(a);
        String key = apiKey(a, "eprescriptions.write");

        String json = "{\"source\":\"EMR\",\"externalRef\":\"RX-1\",\"patientName\":\"Meena\",\"abhaNumber\":\"12345678901234\",\"medicines\":[{\"name\":\"Paracetamol 500\",\"quantity\":10}]}";
        String first = id(send(key, RX, json, null).andExpect(status().isCreated()).andExpect(jsonPath("$.repeated").value(false)));
        send(key, RX, json, null).andExpect(jsonPath("$.repeated").value(true)).andExpect(jsonPath("$.id").value(first));
        read(key, RX).andExpect(status().isForbidden());
        String fhir = """
                {"resourceType":"Bundle","identifier":{"value":"ABDM-7"},"entry":[
                 {"resource":{"resourceType":"Patient","name":[{"given":["Arun"],"family":"Das"}],"identifier":[{"system":"https://healthid.abdm.gov.in","value":"98-7654-3210-9876"}]}},
                 {"resource":{"resourceType":"Practitioner","name":[{"text":"Dr Iyer"}],"identifier":[{"value":"TN-1234"}]}},
                 {"resource":{"resourceType":"MedicationRequest","authoredOn":"2026-12-01T10:00:00Z","medicationCodeableConcept":{"text":"Amoxicillin 500"},
                   "dosageInstruction":[{"text":"1-0-1 for 5 days"}],"dispenseRequest":{"quantity":{"value":10}}}}]}""";
        send(key, RX + "/fhir", fhir, null).andExpect(status().isCreated());
        send(key, RX + "/fhir", "{\"resourceType\":\"Bundle\"}", null).andExpect(jsonPath("$.code").value("EPRESCRIPTION_BUNDLE"));
        read(a.bearer(), RX).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[?(@.source == 'ABDM')].abhaNumber").value("98765432109876"))
                .andExpect(jsonPath("$.items[?(@.source == 'ABDM')].doctorName").value("Dr Iyer"));

        read(b.bearer(), RX).andExpect(jsonPath("$.items").isEmpty());
        send(b.bearer(), RX + "/" + first + "/reject", "{\"reason\":\"no\"}", null).andExpect(status().isNotFound());

        send(a.bearer(), RX + "/" + first + "/dispensed", "{\"branchId\":\"%s\",\"billNo\":\"NOPE\"}".formatted(shop.branch()), null).andExpect(jsonPath("$.code").value("EPRESCRIPTION_BILL"));
        String no = bill(a, shop, "1", "112");
        send(a.bearer(), RX + "/" + first + "/dispensed", "{\"branchId\":\"%s\",\"billNo\":\"%s\"}".formatted(shop.branch(), no), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISPENSED")).andExpect(jsonPath("$.invoiceNo").value(no));
        send(a.bearer(), RX + "/" + first + "/reject", "{\"reason\":\"too late\"}", null).andExpect(jsonPath("$.code").value("EPRESCRIPTION_DONE"));
    }

    private String apiKey(SignedUp who, String... scopes) throws Exception {
        String made = body(send(who.bearer(), "/api/v1/api-keys", "{\"name\":\"%s\",\"scopes\":[\"%s\"]}".formatted(scopes[0], String.join("\",\"", scopes)), null).andExpect(status().isCreated()));
        String token = mvc.perform(post("/api/v1/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("grant_type", "client_credentials")
                .param("client_id", JsonPath.<String>read(made, "$.key.clientId")).param("client_secret", JsonPath.<String>read(made, "$.secret")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(token, "$.access_token");
    }

    private String bill(SignedUp who, Shop shop, String qty, String cash) throws Exception {
        String body = "{\"customerName\":\"Ward\",\"lines\":[{\"itemId\":\"%s\",\"batchId\":\"%s\",\"qty\":\"%s\"}],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"%s\"}]}"
                .formatted(shop.item(), shop.early(), qty, cash);
        return JsonPath.read(body(send(who.bearer(), BILLS, body, UUID.randomUUID()).andExpect(status().isCreated())), "$.docNo");
    }

    private ResultActions change(SignedUp who, String claim, int version, String body) throws Exception {
        return mvc.perform(put(H + "/claims/" + claim).contentType(MediaType.APPLICATION_JSON).content(body).header("If-Match", "\"" + version + "\"").header("Authorization", who.bearer()));
    }

    private ResultActions read(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(body(result), "$.id");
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

}
