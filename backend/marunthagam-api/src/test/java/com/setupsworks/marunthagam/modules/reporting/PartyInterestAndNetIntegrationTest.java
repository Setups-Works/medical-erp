package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

/**
 * Customer outstanding (/masters/customers/[id]/outstanding, PTY-06 + ACC-09) on PostgreSQL 17: open invoices after
 * credit notes and the opening balance are applied oldest first, due dates from the customer's credit days, ageing
 * buckets and their boundaries, the as-of date, branch filter, drafts / cancelled / walk-in / refunded never counted,
 * the total equals the customer ledger's closing balance, a merged customer, validation, 404 for unknown / supplier /
 * doctor / another tenant's customer, permissions (OWNER and ACCOUNTANT). Documents are inserted directly because
 * nothing posts them yet. Synthetic data only.
 */
/**
 * Interest on overdue (PTY-29) and a business that is both customer and supplier (PTY-25) on PostgreSQL 17: the rules, the
 * settings that keep both OFF until switched on, and tenant isolation. Amounts are arbitrary.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyInterestAndNetIntegrationTest {

    private static final String PARTIES = "/api/v1/parties/";
    private static final String LINKS = "/api/v1/party-role-links";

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
    void interestIsOffUntilSwitchedOnThenWorkedOutOnTheBasis() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "intra", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "intrb", "items-terms");
        Books books = books(a);
        UUID customer = party(a, "RETAILER", "Alpha Medicals");
        creditDays(a, customer, 30);
        invoice(a, books, books.branch(), customer, "INV/1", "2026-07-01", "POSTED", "400");   // due 07-31: 137 days late on 12-15
        invoice(a, books, books.branch(), customer, "INV/2", "2026-12-10", "POSTED", "100");   // not yet due

        String body = "{\"ratePct\":\"12\",\"basis\":\"SIMPLE_365\"}";
        // Off by default: the values can be read but not changed, and the report is refused.
        call(get(PARTIES + customer + "/interest"), a).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.bases.length()").value(3)).andExpect(header().string("ETag", "\"0\""));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"0\""), a, body).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_INTEREST_OFF"));
        call(get("/api/v1/customers/" + customer + "/interest?asOf=2026-12-15"), a).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORTING_INTEREST_OFF"));

        setting(a, "party.interest_enabled", "true");
        call(get("/api/v1/customers/" + customer + "/interest?asOf=2026-12-15"), a).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORTING_INTEREST_NOT_SET"));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"0\""), a, "{\"ratePct\":\"12\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_INTEREST_INCOMPLETE"));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"0\""), a, "{\"ratePct\":\"0\",\"basis\":\"SIMPLE_365\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_INTEREST_RATE_INVALID"));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"0\""), a, "{\"ratePct\":\"12\",\"basis\":\"WEEKLY\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_INTEREST_BASIS_INVALID"));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"0\""), a, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.ratePct").value("12")).andExpect(jsonPath("$.basisLabel").value("Simple interest, 365-day year"))
                .andExpect(header().string("ETag", "\"1\""));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"0\""), a, body).andExpect(status().isConflict());

        // 400 x 12 % x 137 / 365 = 18.02; the not-yet-due invoice carries none.
        call(get("/api/v1/customers/" + customer + "/interest?asOf=2026-12-15"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].docNo").value("INV/1"))
                .andExpect(jsonPath("$.lines[0].daysOverdue").value(137)).andExpect(jsonPath("$.lines[0].interest").value("18.02"))
                .andExpect(jsonPath("$.totalInterest").value("18.02")).andExpect(jsonPath("$.totalOverdue").value("400.00"));
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"1\""), a, "{\"ratePct\":\"12\",\"basis\":\"SIMPLE_360\"}").andExpect(status().isOk());
        call(get("/api/v1/customers/" + customer + "/interest?asOf=2026-12-15"), a).andExpect(jsonPath("$.totalInterest").value("18.27"));
        // Compound monthly counts whole 30-day months: 4 months at 1 % a month on 400 = 16.24.
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"2\""), a, "{\"ratePct\":\"12\",\"basis\":\"COMPOUND_MONTHLY\"}").andExpect(status().isOk());
        call(get("/api/v1/customers/" + customer + "/interest?asOf=2026-12-15"), a).andExpect(jsonPath("$.totalInterest").value("16.24"));
        // Clearing both removes the interest.
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"3\""), a, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.ratePct").doesNotExist());

        // Another business sees none of it and cannot set it (with its own switch on, so the answer is the lookup, not the switch).
        setting(b, "party.interest_enabled", "true");
        call(get(PARTIES + customer + "/interest"), b).andExpect(status().isNotFound());
        call(put(PARTIES + customer + "/interest").header("If-Match", "\"4\""), b, body).andExpect(status().isNotFound());
        call(get("/api/v1/customers/" + customer + "/interest"), b).andExpect(status().isNotFound());
        String cashier = staffBearer(a, "CASHIER");
        mvc.perform(put(PARTIES + customer + "/interest").header("Authorization", cashier).header("If-Match", "\"4\"")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
    }

    @Test
    void aBusinessThatIsBothIsLinkedAndNettedOnlyWhenSwitchedOn() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "neta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "netb", "items-terms");
        Books books = books(a);
        UUID customer = party(a, "RETAILER", "Both Ways Pharma");
        UUID supplier = party(a, "SUPPLIER", "Both Ways Pharma");
        UUID stranger = party(a, "SUPPLIER", "Someone Else");
        gstin(a, customer, "33ABCDE1234F1Z5");
        gstin(a, supplier, "33ABCDE1234F1Z5");
        gstin(a, stranger, "33ZZZZZ9999Z1Z5");
        invoice(a, books, books.branch(), customer, "INV/1", "2026-11-01", "POSTED", "1000");
        purchase(a, books, books.branch(), supplier, "PI/1", "2026-11-02", "POSTED", "400");

        String body = "{\"supplierId\":\"" + supplier + "\",\"customerId\":\"" + customer + "\"}";
        call(get(PARTIES + customer + "/role-link"), a).andExpect(status().isNotFound());
        call(post(LINKS), a, "{\"supplierId\":\"" + stranger + "\",\"customerId\":\"" + customer + "\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_ROLE_LINK_GSTIN_DIFFERS"));
        call(post(LINKS), a, "{\"supplierId\":\"" + customer + "\",\"customerId\":\"" + supplier + "\"}").andExpect(status().isNotFound());
        String made = call(post(LINKS), a, body).andExpect(status().isCreated()).andExpect(jsonPath("$.supplierName").value("Both Ways Pharma"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        call(post(LINKS), a, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_ROLE_LINK_EXISTS"));
        call(get(PARTIES + supplier + "/role-link"), a).andExpect(status().isOk()).andExpect(jsonPath("$.customerId").value(customer.toString()));

        // Off by default; on: they owe 1000, we owe 400, so 600 on balance (from either record).
        call(get(PARTIES + customer + "/net-position?asOf=2026-12-15"), a).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORTING_NET_OFF"));
        setting(a, "party.net_outstanding_enabled", "true");
        call(get(PARTIES + customer + "/net-position?asOf=2026-12-15"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.receivable").value("1000.00")).andExpect(jsonPath("$.payable").value("400.00"))
                .andExpect(jsonPath("$.net").value("600.00")).andExpect(jsonPath("$.netSide").value("DR"));
        call(get(PARTIES + supplier + "/net-position?asOf=2026-12-15"), a).andExpect(jsonPath("$.net").value("600.00"));

        // Another business sees neither the link nor the position and cannot unlink.
        setting(b, "party.net_outstanding_enabled", "true");
        call(get(PARTIES + customer + "/role-link"), b).andExpect(status().isNotFound());
        call(get(PARTIES + customer + "/net-position"), b).andExpect(status().isNotFound());
        call(delete(LINKS + "/" + id), b).andExpect(status().isNotFound());
        String cashier = staffBearer(a, "CASHIER");
        mvc.perform(post(LINKS).header("Authorization", cashier).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        call(delete(LINKS + "/" + id), a).andExpect(status().isNoContent());
        call(get(PARTIES + customer + "/net-position"), a).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who, String json) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private void setting(SignedUp who, String key, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())", who.tenantId(), key, value));
    }

    private void gstin(SignedUp who, UUID party, String gstin) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update party set gstin = ? where id = ?", gstin, party));
    }

    private void purchase(SignedUp who, Books books, UUID branch, UUID supplier, String docNo, String date, String status,
            String grand) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, status, taxable_total, grand_total, posted_at,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date, supplier, "S-" + docNo, date, status,
                grand, grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now())));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private void creditDays(SignedUp who, UUID party, int days) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set credit_days = ? where id = ?", days, party));
    }

    private void opening(SignedUp who, UUID party, String amount, String side) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "update party set opening_balance = ?::numeric, opening_side = ? where id = ?", amount, side, party));
    }

    /** A header-only invoice: the ledger reads the grand total. A null customer is a walk-in bill. */
    private void invoice(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date, String status,
            String grand) {
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.company(), books.fy(), docNo, date, customer, status, grand,
                grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Synthetic test cancel" : null));
    }

    private void creditNote(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date,
            String status, String settleMode, String grand) {
        boolean posted = "POSTED".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                    settle_mode, status, taxable_total, grand_total, posted_at, cancelled_at, cancel_reason,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, books.fy(), docNo, date, customer, settleMode, status, grand, grand,
                posted ? Timestamp.from(Instant.now()) : null, cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Synthetic test cancel" : null));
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
}
