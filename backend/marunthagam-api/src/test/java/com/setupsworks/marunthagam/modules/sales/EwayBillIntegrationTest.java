package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.FakeGsp;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The e-way bill workflow (/api/v1/eway-bills, WHS-07) on PostgreSQL 17: threshold, missing data, Part B, record, cancel, export, permissions, another business. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.gsp.allow-insecure=true",
        "meno.security.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.security.vault.key-id=test"
})
@AutoConfigureMockMvc
class EwayBillIntegrationTest {

    private static final String URL = "/api/v1/eway-bills";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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

    private record World(SignedUp owner, UUID company, UUID branch, UUID fy, UUID customer, UUID item) {
    }

    private <T> T as(SignedUp who, java.util.function.Supplier<T> c) {
        return TenantContext.callAs(who.tenantId(), who.userId(), c);
    }

    private World world(String slug, boolean sellerReady) throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, slug, "items-terms");
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID customer = Uuids.v7();
        UUID item = Uuids.v7();
        as(o, () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())""", company, o.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""", branch, o.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", fy, o.tenantId(), company, Date.valueOf(TODAY.minusDays(200)), Date.valueOf(TODAY.plusDays(160)), Date.valueOf(TODAY.minusDays(200)));
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Ravi Stores', true, now(), now())", customer, o.tenantId());
            jdbc.update("insert into item (id, tenant_id, name, hsn_code, is_active, created_at, updated_at) values (?, ?, 'Paracetamol 500', '3004', true, now(), now())", item, o.tenantId());
            if (sellerReady) {
                jdbc.update("update company set registration_type = 'REGULAR', gstin = '33ABCDE1234F1Z7' where id = ?", company);
                jdbc.update("""
                        insert into party_address (id, tenant_id, party_id, address_type, line1, pincode, state_code, city, created_at, updated_at)
                        values (?, ?, ?, 'BILLING', '5 Market Road', '600002', '33', 'Chennai', now(), now())""", Uuids.v7(), o.tenantId(), customer);
            }
            return null;
        });
        return new World(o, company, branch, fy, customer, item);
    }

    private UUID invoice(World w, String docNo, String total, String status) {
        UUID id = Uuids.v7();
        as(w.owner(), () -> {
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type, party_id, customer_name, status, taxable_total, cgst_total, sgst_total, grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, 'WHOLESALE', ?, 'Ravi Stores', ?, ?::numeric, 0, 0, ?::numeric, case when ? = 'POSTED' then now() end, now(), now())""",
                    id, w.owner().tenantId(), w.branch(), w.company(), w.fy(), docNo, Date.valueOf(TODAY.minusDays(1)), w.customer(), status, total, total, status);
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, cgst, sgst, line_total, created_at, updated_at)
                    values (?, ?, ?, ?, 1, ?, 'Paracetamol 500', 10, 10, 12, ?::numeric, 0, 0, ?::numeric, now(), now())""", Uuids.v7(), w.owner().tenantId(), w.branch(), id, w.item(), total, total);
            return null;
        });
        return id;
    }

    private static String partB() {
        return "{\"transportMode\":\"ROAD\",\"vehicleType\":\"REGULAR\",\"vehicleNo\":\"TN 09 AB 1234\",\"transporterName\":\"Swift Roadways\",\"distanceKm\":250}";
    }

    private static String prepare(UUID invoice, String partB) {
        return "{\"invoiceId\":\"%s\",\"partB\":%s}".formatted(invoice, partB);
    }

    private ResultActions read(SignedUp who, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", who.bearer()));
    }

    private ResultActions send(String bearer, MockHttpServletRequestBuilder req, String body, String ifMatch) throws Exception {
        req.header("Authorization", bearer).contentType(JSON).content(body);
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    /** INT-01: a prepared e-way bill is made through the business's provider and its number recorded. */
    @Test
    void anEwayBillCanBeMadeThroughTheProvider() throws Exception {
        World w = world("eway-gsp", true);
        SignedUp o = w.owner();
        UUID big = invoice(w, "INV-GSP", "80000.00", "POSTED");
        String id = JsonPath.read(send(o.bearer(), post(URL), prepare(big, partB()), null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String through = "/api/v1/gst-provider/eway-bills/" + id;
        try (FakeGsp gsp = new FakeGsp()) {
            send(o.bearer(), org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/gst-provider"),
                    "{\"einvoiceUrl\":\"%s\",\"ewayUrl\":\"%s\",\"authHeader\":\"X-Api-Key\",\"key\":\"test-gsp-key\"}".formatted(gsp.url("/einvoice"), gsp.url("/eway")), null)
                    .andExpect(status().isOk());
            String day = TODAY.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            gsp.answer(200, "{\"ewayBillNo\":\"18100000000001\",\"ewayBillDate\":\"%s 10:00:00 AM\",\"validUpto\":\"%s 11:59:00 PM\"}".formatted(day, day));
            send(o.bearer(), post(through), "", "\"5\"").andExpect(status().isConflict());
            send(o.bearer(), post(through), "", "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("GENERATED")).andExpect(jsonPath("$.ewbNo").value("18100000000001"));
            assertThat(gsp.bodies.getLast()).contains("INV-GSP");
        }
    }

    @Test
    void anInvoiceAboveTheLimitIsPreparedRecordedAndCancelledAndTheExportMatchesThePortalFile() throws Exception {
        World w = world("eway-main", true);
        SignedUp o = w.owner();
        UUID big = invoice(w, "INV-BIG", "80000.00", "POSTED");
        UUID small = invoice(w, "INV-SMALL", "20000.00", "POSTED");
        invoice(w, "INV-DRAFT", "90000.00", "DRAFT");

        read(o, URL + "/options").andExpect(status().isOk()).andExpect(jsonPath("$.threshold").value("50000.00")).andExpect(jsonPath("$.modes.length()").value(4));
        read(o, URL + "?status=TO_PREPARE").andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].docNo").value("INV-BIG")).andExpect(jsonPath("$.summary.toPrepare").value(1));
        read(o, URL + "/readiness?invoiceId=" + big).andExpect(jsonPath("$.canPrepare").value(true)).andExpect(jsonPath("$.missing.length()").value(0));
        read(o, URL + "/readiness?invoiceId=" + small).andExpect(jsonPath("$.aboveThreshold").value(false)).andExpect(jsonPath("$.canPrepare").value(false));
        send(o.bearer(), post(URL), prepare(small, partB()), null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EWAY_BELOW_THRESHOLD"));
        send(o.bearer(), post(URL), prepare(big, "{\"transportMode\":\"ROAD\",\"distanceKm\":250}"), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EWAY_PART_B_REQUIRED"));
        send(o.bearer(), post(URL), prepare(big, partB().replace("250", "0")), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EWAY_DISTANCE_INVALID"));
        send(o.bearer(), post(URL), prepare(big, partB().replace("TN 09 AB 1234", "!!")), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EWAY_VEHICLE_INVALID"));

        String created = send(o.bearer(), post(URL), prepare(big, partB()), null).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PREPARED"))
                .andExpect(jsonPath("$.value").value("80000.00")).andExpect(jsonPath("$.validityDays").value(2)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        send(o.bearer(), post(URL), prepare(big, partB()), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EWAY_ALREADY_PREPARED"));
        read(o, URL + "?status=PREPARED").andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.summary.prepared").value(1)).andExpect(jsonPath("$.summary.toPrepare").value(0));

        // Part B changes only at the version the person saw.
        String body = partB().replace("250", "650");
        send(o.bearer(), put(URL + "/" + id), body, "\"7\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        send(o.bearer(), put(URL + "/" + id), body, "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.distanceKm").value(650)).andExpect(jsonPath("$.validityDays").value(4)).andExpect(jsonPath("$.version").value(1));

        // The export is the portal's file.
        String file = mvc.perform(get(URL + "/export?ids=" + id).header("Authorization", o.bearer())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(file, "$.version")).isEqualTo("1.0.0621");
        assertThat((String) JsonPath.read(file, "$.billLists[0].docNo")).isEqualTo("INV-BIG");
        assertThat((String) JsonPath.read(file, "$.billLists[0].fromGstin")).isEqualTo("33ABCDE1234F1Z7");
        assertThat((String) JsonPath.read(file, "$.billLists[0].toGstin")).isEqualTo("URP");
        assertThat((String) JsonPath.read(file, "$.billLists[0].vehicleNo")).isEqualTo("TN09AB1234");
        assertThat((Integer) JsonPath.read(file, "$.billLists[0].itemList[0].hsnCode")).isEqualTo(3004);

        // The number the portal gave is recorded once.
        String rec = "{\"ewbNo\":\"123456789012\",\"generatedOn\":\"%s\",\"validUntil\":\"%s\"}".formatted(TODAY, TODAY.plusDays(4));
        send(o.bearer(), post(URL + "/" + id + "/generated"), rec.replace("123456789012", "12"), "\"1\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EWAY_NUMBER_INVALID"));
        send(o.bearer(), post(URL + "/" + id + "/generated"), rec.replace(TODAY.plusDays(4).toString(), TODAY.minusDays(1).toString()), "\"1\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EWAY_VALID_UNTIL_INVALID"));
        send(o.bearer(), post(URL + "/" + id + "/generated"), rec, "\"1\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("GENERATED")).andExpect(jsonPath("$.ewbNo").value("123456789012"));
        send(o.bearer(), put(URL + "/" + id), body, "\"2\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EWAY_NOT_PREPARED"));
        read(o, URL + "?status=GENERATED").andExpect(jsonPath("$.items[0].ewbNo").value("123456789012"));

        // Cancelling frees the invoice for a new bill.
        send(o.bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"\"}", "\"2\"").andExpect(status().isBadRequest());
        send(o.bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"Goods not moved\"}", "\"2\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        read(o, URL + "?status=CANCELLED").andExpect(jsonPath("$.items.length()").value(1));
        read(o, URL + "?status=TO_PREPARE").andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(URL + "/export?ids=" + id).header("Authorization", o.bearer())).andExpect(status().isConflict());
        send(o.bearer(), post(URL), prepare(big, partB()), null).andExpect(status().isCreated());
        read(o, URL + "?q=a").andExpect(status().isBadRequest());
        read(o, URL + "?status=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void missingSellerAndCustomerDataIsNamed() throws Exception {
        World w = world("eway-missing", false);
        UUID big = invoice(w, "INV-BIG", "80000.00", "POSTED");
        send(w.owner().bearer(), post(URL), prepare(big, partB()), null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EWAY_DATA_MISSING"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("GSTIN")));
        read(w.owner(), URL + "/readiness?invoiceId=" + big).andExpect(jsonPath("$.canPrepare").value(false)).andExpect(jsonPath("$.missing.length()").value(org.hamcrest.Matchers.greaterThan(0)));
    }

    @Test
    void theDatabaseRefusesAnInconsistentBill() throws Exception {
        World w = world("eway-db", true);
        UUID big = invoice(w, "INV-BIG", "80000.00", "POSTED");
        assertThatThrownBy(() -> as(w.owner(), () -> jdbc.update("""
                insert into eway_bill (id, tenant_id, branch_id, invoice_id, status, doc_no, doc_date, consignment_value, transport_mode, distance_km, created_at, updated_at)
                values (?, ?, ?, ?, 'PREPARED', 'INV-BIG', ?, 80000, 'ROAD', 250, now(), now())""", Uuids.v7(), w.owner().tenantId(), w.branch(), big, Date.valueOf(TODAY))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void permissionsAndAnotherBusinessAreRefused() throws Exception {
        World a = world("eway-a", true);
        World b = world("eway-b", true);
        UUID big = invoice(a, "INV-BIG", "80000.00", "POSTED");
        String id = JsonPath.read(send(a.owner().bearer(), post(URL), prepare(big, partB()), null).andReturn().getResponse().getContentAsString(), "$.id");

        // A pharmacist has neither permission.
        String clerk = staff(a.owner(), "PHARMACIST");
        mvc.perform(get(URL).header("Authorization", clerk)).andExpect(status().isForbidden());
        send(clerk, post(URL), prepare(big, partB()), null).andExpect(status().isForbidden());

        // Another business sees nothing and changes nothing.
        read(b.owner(), URL).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        read(b.owner(), URL + "/" + id).andExpect(status().isNotFound());
        read(b.owner(), URL + "/readiness?invoiceId=" + big).andExpect(status().isNotFound());
        send(b.owner().bearer(), post(URL), prepare(big, partB()), null).andExpect(status().isNotFound());
        send(b.owner().bearer(), put(URL + "/" + id), partB(), "\"0\"").andExpect(status().isNotFound());
        send(b.owner().bearer(), post(URL + "/" + id + "/cancel"), "{\"reason\":\"x\"}", "\"0\"").andExpect(status().isNotFound());
        mvc.perform(get(URL + "/export?ids=" + id).header("Authorization", b.owner().bearer())).andExpect(status().isNotFound());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), java.time.Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
