package com.setupsworks.meno.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.identity.domain.AppUser;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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

/** Patient prescription history (CMP-08): closed without consent, minimum data with it, a recorded purpose, branch scoping, access events and cross-tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class PatientHistoryIntegrationTest {

    private static final String BASE = "/api/v1/customers/";
    /** Written out in full: AgentGuardsTest looks for the controller's own path in the cross-tenant tests. */
    private static final String HISTORY = "/api/v1/customers/{customerId}/prescription-history";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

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

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void historyOpensOnlyWithConsentShowsMinimumDataAndLogsEveryPrescription() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "patienthist", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "patienthistb", "items-terms");
        Books books = books(owner);
        UUID second = branch(owner, books, "Second shop", "SEC");
        UUID customer = party(owner, "CUSTOMER", "Hist Customer", null, null);
        UUID i1 = invoice(owner, books, books.branch(), customer, "INV/1", "2026-12-01", "POSTED", "10", null);
        UUID i2 = invoice(owner, books, second, customer, "INV/2", "2026-12-02", "POSTED", "10", null);
        UUID rx1 = capture(owner, books.branch(), i1, "RX-1", "2026-12-01");
        UUID rx2 = capture(owner, second, i2, "RX-2", "2026-12-02");
        String url = HISTORY.replace("{customerId}", customer.toString());

        // No consent on record: closed, nothing listed, nothing logged.
        call(get(url + "?purpose=DISPENSING"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.consentRecorded").value(false)).andExpect(jsonPath("$.items.length()").value(0));
        assertThat(accessEvents(owner)).isZero();

        // Consent given with the health profile.
        mvc.perform(put(BASE + customer + "/health").header("Authorization", owner.bearer()).contentType(JSON).content("{\"allergies\":\"none\",\"consent\":true}")).andExpect(status().isOk());
        // A purpose is required and closed.
        call(get(url), owner).andExpect(status().isBadRequest());
        call(get(url + "?purpose=CURIOSITY"), owner).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMPLIANCE_ACCESS_PURPOSE_INVALID"));
        assertThat(accessEvents(owner)).isZero();
        String body = call(get(url + "?purpose=customer_request"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.consentRecorded").value(true)).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].rxNumber").value("RX-2")).andExpect(jsonPath("$.items[0].medicines[0].drugName").value("Synthetic drug")).andExpect(jsonPath("$.items[0].medicines[0].quantity").value(2))
                .andExpect(jsonPath("$.items[1].invoiceNumber").value("INV/1")).andReturn().getResponse().getContentAsString();
        // Minimum data: no patient name, address, batch, manufacturer or file in the answer.
        assertThat(body).doesNotContain("Synthetic Patient").doesNotContain("BATCH1").doesNotContain("Synthetic maker").doesNotContain("patientName").doesNotContain("attachments");
        assertThat(accessEvents(owner)).isEqualTo(2);
        assertThat(accessEventsFor(owner, rx1, "CUSTOMER_REQUEST")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PRESCRIPTION_ACCESS' and entity_id = '" + rx2 + "'")).isEqualTo(1);
        // Paging.
        call(get(url + "?purpose=DISPENSING&size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].rxNumber").value("RX-1")).andExpect(jsonPath("$.totalPages").value(2));

        // A pharmacist at the first branch only sees that branch's prescription.
        String ph = staffBearer(owner, "PHARMACIST", books.branch());
        mvc.perform(get(url + "?purpose=DISPENSING").header("Authorization", ph)).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].rxNumber").value("RX-1"));
        // Billing operators don't hold the permission.
        String bo = staffBearer(owner, "BILLING_OPERATOR", books.branch());
        mvc.perform(get(url + "?purpose=DISPENSING").header("Authorization", bo)).andExpect(status().isForbidden());

        // Withdrawing consent erases the profile and closes the history again.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(BASE + customer + "/health").header("Authorization", owner.bearer())).andExpect(status().isNoContent());
        call(get(url + "?purpose=DISPENSING"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.consentRecorded").value(false)).andExpect(jsonPath("$.items.length()").value(0));

        // Unknown customer, a supplier-type party and another tenant.
        call(get(BASE + UUID.randomUUID() + "/prescription-history?purpose=DISPENSING"), owner).andExpect(status().isNotFound());
        call(get(url + "?purpose=DISPENSING"), other).andExpect(status().isNotFound());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    /** A prescription through the real endpoint (sealed patient name) with one register line, linked to a posted sale. */
    private UUID capture(SignedUp who, UUID branch, UUID invoice, String rxNumber, String rxDate) throws Exception {
        String body = "{\"branchId\":\"" + branch + "\",\"schedule\":\"H\",\"rxNumber\":\"" + rxNumber + "\",\"rxDate\":\"" + rxDate + "\",\"patientName\":\"Synthetic Patient\",\"invoiceId\":\"" + invoice
                + "\",\"lines\":[{\"drugName\":\"Synthetic drug\",\"quantity\":\"2\",\"manufacturer\":\"Synthetic maker\",\"batchNo\":\"BATCH1\",\"expiryDate\":\"2030-01-31\"}]}";
        String res = mvc.perform(post("/api/v1/prescriptions").header("Authorization", who.bearer()).contentType(JSON).content(body)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID branch(SignedUp who, Books books, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                    city, state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), books.company(), name, code));
        return id;
    }

    private UUID party(SignedUp who, String type, String name, String code, String phone) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, code, phone, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, code, phone, now, now));
        return id;
    }

    /** A header-only invoice: the history reads the grand total. A null customer is a walk-in bill. */
    private UUID invoice(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date, String status,
            String grand, String paymentMode) {
        UUID id = Uuids.v7();
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, payment_mode_label, posted_at, cancelled_at, cancel_reason,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, customer, status, grand, grand,
                paymentMode, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Synthetic test cancel" : null));
        return id;
    }

    private long accessEvents(SignedUp who) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select count(*) from prescription_access_event where tenant_id = ?", Long.class, who.tenantId()));
        return n == null ? 0 : n;
    }

    /** A staff user of the role, working only at {@code branch} (none when null). */
    private String staffBearer(SignedUp owner, String role, UUID branch) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        if (branch != null) {
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                    "insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                    user.getId(), owner.tenantId(), branch));
        }
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
    private long accessEventsFor(SignedUp who, UUID rx, String purpose) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select count(*) from prescription_access_event where tenant_id = ? and prescription_id = ? and purpose = ?",
                Long.class, who.tenantId(), rx, purpose));
        return n == null ? 0 : n;
    }

}
