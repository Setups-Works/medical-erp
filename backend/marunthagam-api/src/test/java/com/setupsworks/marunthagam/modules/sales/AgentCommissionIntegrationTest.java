package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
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

/** Agent master, the agent and commission % of a customer, the commission report and vouchers (PTY-28). Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class AgentCommissionIntegrationTest {

    private static final String AGENTS = "/api/v1/document-masters/agents";
    private static final String REPORT = "/api/v1/reports/agent-commission?from=2026-06-01&to=2026-12-01";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void agentMasterIsValidatedAndKeptPerBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "agentm1", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "agentm2", "items-terms");

        json(post(AGENTS), owner, "{\"code\":\"a1\",\"name\":\"Asha\",\"pan\":\"wrong\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_MASTER_PAN_INVALID"));
        String id = agent(owner, "{\"code\":\"a1\",\"name\":\"Asha\",\"pan\":\"abcde1234f\",\"commissionPercent\":\"2.5\"}");
        json(post(AGENTS), owner, "{\"code\":\"A1\",\"name\":\"Other\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_AGENT_CODE_TAKEN"));
        json(post(AGENTS), owner, "{\"code\":\"A2\",\"name\":\"  asha \"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALES_AGENT_NAME_TAKEN"));
        call(get(AGENTS + "?q=ash"), owner).andExpect(jsonPath("$.items[0].code").value("A1"))
                .andExpect(jsonPath("$.items[0].pan").value("ABCDE1234F"))
                .andExpect(jsonPath("$.items[0].commissionPercent").value("2.50"));
        json(put(AGENTS + "/" + id).header("If-Match", "\"0\""), owner,
                "{\"code\":\"A1\",\"name\":\"Asha K\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(1));

        call(get(AGENTS), stranger).andExpect(jsonPath("$.totalItems").value(0));
        json(put(AGENTS + "/" + id).header("If-Match", "\"1\""), stranger,
                "{\"code\":\"A1\",\"name\":\"Mine\",\"active\":true}").andExpect(status().isNotFound());
        mvc.perform(post(AGENTS).header("Authorization", staffBearer(owner, "BILLING_OPERATOR"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"B1\",\"name\":\"B\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void commissionUsesTheCustomersOwnPercentAndCanBePosted() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "agentc1", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "agentc2", "items-terms");
        Books b = books(owner);
        String ravi = retailer(owner, "Ravi Medicals", "9876543210");
        String meena = retailer(owner, "Meena Stores", "9876543211");
        String asha = agent(owner, "{\"code\":\"A1\",\"name\":\"Asha\",\"commissionPercent\":\"2\"}");
        String theirs = agent(stranger, "{\"code\":\"A1\",\"name\":\"Theirs\"}");

        String raviSetup = "/api/v1/customers/" + ravi + "/sales-setup";
        json(put(raviSetup), owner, "{\"agentId\":\"%s\"}".formatted(theirs)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_AGENT_INVALID"));
        json(put(raviSetup), owner, "{\"agentCommissionPercent\":3}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SALES_COMMISSION_INVALID"));
        json(put(raviSetup), owner, "{\"agentId\":\"%s\",\"agentCommissionPercent\":101}".formatted(asha))
                .andExpect(status().isBadRequest());
        json(put(raviSetup), owner, "{\"agentId\":\"%s\",\"agentCommissionPercent\":5}".formatted(asha))
                .andExpect(status().isOk()).andExpect(jsonPath("$.agentCommissionPercent").value("5.00"));
        json(put("/api/v1/customers/" + meena + "/sales-setup"), owner, "{\"agentId\":\"%s\"}".formatted(asha))
                .andExpect(status().isOk());

        priced(owner, invoice(owner, b, b.branch(), "AG-1", "2026-06-10", "POSTED", UUID.fromString(ravi), null), "1000", "0", "1000", owner.userId());
        priced(owner, invoice(owner, b, b.branch(), "AG-2", "2026-06-11", "POSTED", UUID.fromString(meena), null), "500", "0", "500", owner.userId());
        priced(owner, invoice(owner, b, b.branch(), "AG-3", "2026-06-12", "CANCELLED", UUID.fromString(ravi), null), "999", "0", "999", owner.userId());

        // Ravi at their own 5% (50.00) and Meena at the agent's 2% (10.00).
        call(get(REPORT), owner).andExpect(status().isOk()).andExpect(jsonPath("$.payeeType").value("AGENT"))
                .andExpect(jsonPath("$.totals.netSales").value("1500.00"))
                .andExpect(jsonPath("$.totals.commission").value("60.00"))
                .andExpect(jsonPath("$.items[0].customers.length()").value(2));
        String csv = call(get(REPORT.replace("?", "/export?")).header("Accept", "text/csv"), owner)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("A1,Asha,2.00,2,1500.00,0.00,1500.00,60.00");
        call(get(REPORT + "&q=nobody"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/reports/agent-commission?from=2026-07-01&to=2026-06-01"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(REPORT), stranger).andExpect(jsonPath("$.totals.commission").value("0.00"));
        mvc.perform(get(REPORT).header("Authorization", staffBearer(owner, "BILLING_OPERATOR")))
                .andExpect(status().isForbidden());

        String vouchers = "/api/v1/accounting/commission-vouchers";
        call(get(vouchers), owner).andExpect(jsonPath("$.payees[0].payeeType").value("AGENT"));
        String body = "{\"id\":\"%s\",\"payeeType\":\"AGENT\",\"agentId\":\"%s\",\"from\":\"2026-06-01\",\"to\":\"2026-06-30\"}";
        json(post(vouchers), stranger, body.formatted(UUID.randomUUID(), asha)).andExpect(status().isBadRequest());
        json(post(vouchers), owner, body.formatted(UUID.randomUUID(), asha)).andExpect(status().isOk())
                .andExpect(jsonPath("$.payeeName").value("Asha")).andExpect(jsonPath("$.commission").value("60.00"))
                .andExpect(jsonPath("$.percent").value("4.00"));
        json(post(vouchers), owner, body.formatted(UUID.randomUUID(), asha)).andExpect(status().isConflict());
    }

    private ResultActions json(MockHttpServletRequestBuilder req, SignedUp who, String body) throws Exception {
        return call(req.contentType(MediaType.APPLICATION_JSON).content(body), who);
    }

    private String agent(SignedUp who, String body) throws Exception {
        return JsonPath.read(json(post(AGENTS), who, body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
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

    private AppUser staffUser(SignedUp owner, String role) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), UUID.randomUUID() + "@staff.test", passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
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

    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status, UUID party,
            String customerName) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, status, gross_total, discount_total, taxable_total, cgst_total, sgst_total,
                    round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, 0, 0, 0, 0, 0, 0, 0, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, party, customerName, status,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
    }

    private void priced(SignedUp who, UUID invoice, String gross, String discount, String grand, UUID by) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update sales_invoice set gross_total = ?::numeric, discount_total = ?::numeric, grand_total = ?::numeric, taxable_total = ?::numeric, created_by = ? where id = ?", gross, discount, grand, grand, by, invoice));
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
