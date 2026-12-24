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

/** Sub-stockist accounting (WHS-18): supplies, secondary sales, settlement and tenant isolation. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SubStockistIntegrationTest {

    private static final String BASE = "/api/v1/sub-stockists";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void arrangementSuppliesAndSettlementStayWithinTheTenant() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "substock1", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "substock2", "items-terms");
        Books b = books(owner);
        UUID ravi = UUID.fromString(retailer(owner, "Ravi Medicals", "9876543210"));
        invoice(owner, b, b.branch(), "S-1", "2026-06-10", "WHOLESALE", ravi, "1100");
        invoice(owner, b, b.branch(), "S-2", "2026-05-10", "WHOLESALE", ravi, "900"); // before the start date

        String body = "{\"customerId\":\"%s\",\"startDate\":\"2026-06-01\",\"commissionPercent\":\"2\"}".formatted(ravi);
        String id = JsonPath.read(json(post(BASE), owner, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.commissionPercent").value("2.00")).andReturn().getResponse().getContentAsString(), "$.id");
        json(post(BASE), owner, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUBSTOCKIST_DUPLICATE"));
        String one = BASE + "/" + id;

        call(get(one + "/supplies"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].docNo").value("S-1"));
        call(get(one + "/stock"), owner).andExpect(jsonPath("$.length()").value(0));
        call(get(one + "/claims"), owner).andExpect(jsonPath("$.length()").value(0));
        call(get(one + "/sales"), owner).andExpect(jsonPath("$.totalItems").value(0));

        String sale = "{\"docDate\":\"2026-06-12\",\"soldTo\":\"Village Shop\",\"lines\":[{\"itemId\":\"%s\",\"qty\":\"1\",\"rate\":\"10\"}]}"
                .formatted(UUID.randomUUID());
        json(post(one + "/sales").header("Idempotency-Key", UUID.randomUUID()), owner, sale).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SUBSTOCKIST_ITEM_NOT_SUPPLIED"));

        String june = "{\"from\":\"2026-06-01\",\"to\":\"2026-06-30\"}";
        UUID key = UUID.randomUUID();
        String settled = JsonPath.read(json(post(one + "/settlements").header("Idempotency-Key", key), owner, june)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.commissionAmount").value("0.00")).andReturn()
                .getResponse().getContentAsString(), "$.id");
        json(post(one + "/settlements").header("Idempotency-Key", key), owner, june).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(settled));
        json(post(one + "/settlements").header("Idempotency-Key", UUID.randomUUID()), owner, june).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSTOCKIST_PERIOD_SETTLED"));
        call(get(one + "/settlements/preview?from=2026-06-01&to=2026-06-30"), owner).andExpect(jsonPath("$.secondaryValue").value("0.00"));

        // Another business sees and changes nothing.
        call(get(BASE), stranger).andExpect(jsonPath("$.totalItems").value(0));
        for (String path : new String[] {"", "/stock", "/supplies", "/claims", "/sales", "/settlements"}) {
            call(get(one + path), stranger).andExpect(status().isNotFound());
        }
        call(get(one + "/settlements/preview?from=2026-06-01&to=2026-06-30"), stranger).andExpect(status().isNotFound());
        json(put(one).header("If-Match", "\"0\""), stranger, "{\"startDate\":\"2026-06-01\",\"active\":true}").andExpect(status().isNotFound());
        json(post(one + "/sales").header("Idempotency-Key", UUID.randomUUID()), stranger, sale).andExpect(status().isNotFound());
        json(post(one + "/sales/" + UUID.randomUUID() + "/cancel").header("If-Match", "\"0\""), stranger, "{\"reason\":\"x\"}")
                .andExpect(status().isNotFound());
        json(post(one + "/settlements").header("Idempotency-Key", UUID.randomUUID()), stranger, june).andExpect(status().isNotFound());
        json(post(one + "/settlements/" + settled + "/cancel").header("If-Match", "\"0\""), stranger, "{\"reason\":\"x\"}")
                .andExpect(status().isNotFound());
        json(post(BASE), stranger, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SUBSTOCKIST_CUSTOMER_INVALID"));
        mvc.perform(get(BASE).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))).andExpect(status().isForbidden());

        json(post(one + "/settlements/" + settled + "/cancel").header("If-Match", "\"0\""), owner, "{\"reason\":\"Wrong month\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        json(put(one).header("If-Match", "\"0\""), owner, "{\"startDate\":\"2026-06-01\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(1));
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
