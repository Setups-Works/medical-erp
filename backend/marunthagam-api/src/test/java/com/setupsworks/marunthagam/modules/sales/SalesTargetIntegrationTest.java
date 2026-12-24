package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Sales targets, achievement, incentive slabs and the leaderboard (WHS-22). Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesTargetIntegrationTest {

    private static final String TARGETS = "/api/v1/sales-targets";
    private static final String JUNE = "?from=2026-06-01&to=2026-06-30";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void achievementIncentiveAndLeaderboardFollowPostedWholesaleSales() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "target1", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "target2", "items-terms");
        Books b = books(owner);
        UUID ravi = UUID.fromString(retailer(owner, "Ravi Medicals", "9876543210"));
        UUID meena = UUID.fromString(retailer(owner, "Meena Stores", "9876543211"));
        String arun = salesman(owner, "ARUN", "Arun");
        String bala = salesman(owner, "BALA", "Bala");
        json(put("/api/v1/customers/" + ravi + "/sales-setup"), owner, "{\"salesmanId\":\"%s\"}".formatted(arun)).andExpect(status().isOk());

        invoice(owner, b, b.branch(), "T-1", "2026-06-10", "WHOLESALE", ravi, "1100");
        invoice(owner, b, b.branch(), "T-2", "2026-06-11", "RETAIL", ravi, "5000"); // counter sale: not counted
        invoice(owner, b, b.branch(), "T-3", "2026-07-01", "WHOLESALE", ravi, "7000"); // outside the period
        invoice(owner, b, b.branch2(), "T-4", "2026-06-12", "WHOLESALE", meena, "400"); // no salesman

        String id = JsonPath.read(json(post(TARGETS), owner, target("SALESMAN", "\"salesmanId\":\"" + arun + "\"", "1000",
                ",\"incentiveType\":\"PERCENT_ALL\",\"slabs\":[{\"fromPercent\":\"100\",\"reward\":\"2\"},{\"fromPercent\":\"80\",\"reward\":\"1\"}]"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.achieved").value("1100.00")).andExpect(jsonPath("$.percent").value("110.00"))
                .andExpect(jsonPath("$.reached").value(true)).andExpect(jsonPath("$.incentive").value("22.00"))
                .andExpect(jsonPath("$.slabs[0].fromPercent").value("80.00")).andReturn().getResponse().getContentAsString(), "$.id");
        json(post(TARGETS), owner, target("SALESMAN", "\"salesmanId\":\"" + bala + "\"", "1000", "")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.achieved").value("0.00")).andExpect(jsonPath("$.incentive").doesNotExist());
        json(post(TARGETS), owner, target("AREA", "\"area\":\"example city\"", "3000", "")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Example City")).andExpect(jsonPath("$.achieved").value("1500.00"));

        call(get(TARGETS + JUNE), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(TARGETS + JUNE + "&scope=AREA"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(TARGETS + "?from=2026-08-01&to=2026-08-31"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(TARGETS + "/leaderboard" + JUNE), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Arun")).andExpect(jsonPath("$.items[0].rank").value(1))
                .andExpect(jsonPath("$.items[1].averagePercent").value("0.00")).andExpect(jsonPath("$.incentiveTotal").value("22.00"));
        call(get(TARGETS + "/options"), owner).andExpect(jsonPath("$.salesmen.length()").value(2)).andExpect(jsonPath("$.areas[0]").value("Example City"));

        // Another business sees and changes nothing.
        call(get(TARGETS + JUNE), stranger).andExpect(jsonPath("$.totalItems").value(0));
        call(get(TARGETS + "/" + id), stranger).andExpect(status().isNotFound());
        json(put(TARGETS + "/" + id).header("If-Match", "\"0\""), stranger, terms("5", "")).andExpect(status().isNotFound());
        call(delete(TARGETS + "/" + id).header("If-Match", "\"0\""), stranger).andExpect(status().isNotFound());
        json(post(TARGETS), stranger, target("SALESMAN", "\"salesmanId\":\"" + arun + "\"", "1000", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_TARGET_SALESMAN_INVALID"));
        mvc.perform(get(TARGETS).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());

        json(put(TARGETS + "/" + id).header("If-Match", "\"0\""), owner, terms("2200", "")).andExpect(status().isOk())
                .andExpect(jsonPath("$.percent").value("50.00")).andExpect(jsonPath("$.version").value(1)).andExpect(jsonPath("$.slabs.length()").value(0));
        call(delete(TARGETS + "/" + id).header("If-Match", "\"0\""), owner).andExpect(status().isConflict());
        call(delete(TARGETS + "/" + id).header("If-Match", "\"1\""), owner).andExpect(status().isNoContent());
        call(get(TARGETS + "/" + id), owner).andExpect(status().isNotFound());
        Long audited = TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.queryForObject("select count(*) from audit_log where entity_type = 'SALES_TARGET'", Long.class));
        assertThat(audited).isEqualTo(5);
    }

    @Test
    void refusesWhatMakesNoSense() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "target3", "items-terms");
        retailer(owner, "Ravi Medicals", "9876543210");
        String arun = "\"salesmanId\":\"" + salesman(owner, "ARUN", "Arun") + "\"";
        String city = "\"area\":\"Example City\"";
        String slab = ",\"incentiveType\":\"FIXED\",\"slabs\":[{\"fromPercent\":\"100\",\"reward\":\"500\"}]";

        refused(owner, target("AREA", "\"area\":\"Nowhere\"", "1000", ""), "SALES_TARGET_AREA_INVALID");
        refused(owner, target("AREA", city, "0", ""), "SALES_TARGET_AMOUNT_INVALID");
        refused(owner, target("AREA", city, "1000", slab), "SALES_TARGET_INCENTIVE_INVALID"); // nobody to pay
        refused(owner, target("SALESMAN", arun, "1000", slab).replace("\"100\"", "\"1001\""), "SALES_TARGET_SLAB_INVALID");
        refused(owner, target("SALESMAN", arun, "1000", "").replace("VALUE", "QTY"), "SALES_TARGET_MEASURE_INVALID");
        refused(owner, target("SALESMAN", arun, "1000", "").replace("2026-06-30", "2026-05-30"), "SALES_TARGET_DATES_INVALID");
        refused(owner, target("PRODUCT", "\"itemId\":\"" + UUID.randomUUID() + "\"", "1000", ""), "SALES_TARGET_ITEM_INVALID");
        refused(owner, target("COMPANY", "\"manufacturerId\":\"" + UUID.randomUUID() + "\"", "1000", ""), "SALES_TARGET_COMPANY_INVALID");
        json(post(TARGETS), owner, target("SALESMAN", arun, "1000", slab)).andExpect(status().isCreated());
        json(post(TARGETS), owner, target("SALESMAN", arun, "2000", "")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_TARGET_DUPLICATE"));
    }

    private void refused(SignedUp who, String body, String code) throws Exception {
        json(post(TARGETS), who, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    private static String target(String scope, String subject, String amount, String more) {
        return "{\"scope\":\"%s\",%s,\"measure\":\"VALUE\",".formatted(scope, subject) + terms(amount, more).substring(1);
    }

    private static String terms(String amount, String more) {
        return "{\"target\":\"%s\",\"from\":\"2026-06-01\",\"to\":\"2026-06-30\"%s}".formatted(amount, more);
    }

    private String salesman(SignedUp who, String code, String name) throws Exception {
        return JsonPath.read(json(post("/api/v1/document-masters/salesmen"), who, "{\"code\":\"%s\",\"name\":\"%s\"}".formatted(code, name))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions json(MockHttpServletRequestBuilder req, SignedUp who, String body) throws Exception {
        return call(req.contentType(MediaType.APPLICATION_JSON).content(body), who);
    }

    private String retailer(SignedUp who, String name, String mobile) throws Exception {
        String body = """
                {"name":"%s","kind":"RETAILER","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","mobile":"%s"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}],
                 "licences":[{"kind":"FSSAI","number":"12345678901234","validTo":"2030-03-31"}]}""".formatted(name, mobile);
        return JsonPath.read(json(post("/api/v1/customers"), who, body).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id");
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now()),
                           (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company(), books.branch2(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String saleType, UUID party,
            String taxable) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type, party_id,
                    status, gross_total, discount_total, taxable_total, cgst_total, sgst_total,
                    round_off, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, 'POSTED', ?::numeric, 0, ?::numeric, 0, 0, 0, ?::numeric, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, saleType, party, taxable, taxable, taxable,
                Timestamp.from(Instant.now())));
        return id;
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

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
}
