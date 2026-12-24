package com.setupsworks.marunthagam.modules.accounting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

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
 * Contra vouchers (PTY-25) and interest debit notes (PTY-29) on PostgreSQL 17: both off until their setting is on, the
 * limits, the voucher each posts, replay by Idempotency-Key, reversal, nothing charged twice, tenant isolation and
 * permissions. Documents are inserted directly because nothing posts sales yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PartyAdjustmentIntegrationTest {

    private static final String BASE = "/api/v1/accounting/party-adjustments";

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
    void aContraSetsOneBalanceAgainstTheOtherWithinTheLimitsAndCanBeReversed() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cona", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "conb", "items-terms");
        Books books = books(a);
        series(a, books, "CNT");
        UUID customer = party(a, "RETAILER", "Both Ways Pharma");
        UUID supplier = party(a, "SUPPLIER", "Both Ways Pharma");
        gstin(a, customer);
        gstin(a, supplier);
        invoice(a, books, customer, "INV/1", "2026-11-01", "1000");
        purchase(a, books, supplier, "PI/1", "2026-11-02", "400");
        call(post("/api/v1/party-role-links"), a, "{\"supplierId\":\"" + supplier + "\",\"customerId\":\"" + customer + "\"}")
                .andExpect(status().isCreated());

        String body = "{\"partyId\":\"" + customer + "\",\"amount\":\"150.50\",\"narration\":\"Agreed by phone\"}";
        // Off by default, and the list says so.
        call(get(BASE + "?kind=CONTRA&customerId=" + customer), a).andExpect(jsonPath("$.enabled").value(false));
        call(post(BASE + "/contra"), a, body).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_CONTRA_OFF"));
        setting(a, "party.contra_enabled", "true");

        // Bad amounts and more than the smaller balance (400) are refused.
        call(post(BASE + "/contra"), a, "{\"partyId\":\"" + customer + "\",\"amount\":\"0\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_AMOUNT_INVALID"));
        call(post(BASE + "/contra"), a, "{\"partyId\":\"" + customer + "\",\"amount\":\"10.555\"}").andExpect(status().isUnprocessableEntity());
        call(post(BASE + "/contra"), a, "{\"partyId\":\"" + customer + "\",\"amount\":\"400.01\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_CONTRA_EXCEEDS"));

        String made = mvc.perform(post(BASE + "/contra").header("Authorization", a.bearer()).header("Idempotency-Key", "contra-key-0001")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("CONTRA")).andExpect(jsonPath("$.amount").value("150.50"))
                .andExpect(jsonPath("$.status").value("POSTED")).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("CNT")))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");

        // A replay returns the same voucher; the same key for another amount is refused.
        mvc.perform(post(BASE + "/contra").header("Authorization", a.bearer()).header("Idempotency-Key", "contra-key-0001")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        mvc.perform(post(BASE + "/contra").header("Authorization", a.bearer()).header("Idempotency-Key", "contra-key-0001")
                .contentType(MediaType.APPLICATION_JSON).content(body.replace("150.50", "151.50"))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMMON_IDEMPOTENCY_MISMATCH"));

        // The books: one balanced voucher, Dr the supplier's ledger, Cr the customer's.
        assertThat(count(a, "select count(*) from voucher where voucher_type = 'CONTRA' and total = 150.50")).isEqualTo(1);
        assertThat(count(a, "select count(*) from voucher_entry e join ledger_account l on l.id = e.ledger_id "
                + "where e.side = 'DR' and l.kind = 'LIABILITY' and l.name = 'Both Ways Pharma'")).isEqualTo(1);
        assertThat(count(a, "select count(*) from voucher_entry e join ledger_account l on l.id = e.ledger_id "
                + "where e.side = 'CR' and l.kind = 'ASSET' and l.party_id = '" + customer + "'")).isEqualTo(1);

        // What is left to set off falls by what was set off.
        call(get(BASE + "/contra-available?partyId=" + supplier), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadySetOff").value("150.50")).andExpect(jsonPath("$.available").value("249.50"));
        call(post(BASE + "/contra"), a, "{\"partyId\":\"" + customer + "\",\"amount\":\"249.51\"}").andExpect(status().isUnprocessableEntity());
        setting(a, "party.net_outstanding_enabled", "true");
        call(get("/api/v1/parties/" + customer + "/net-position"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.setOff").value("150.50")).andExpect(jsonPath("$.receivable").value("849.50"))
                .andExpect(jsonPath("$.payable").value("249.50")).andExpect(jsonPath("$.net").value("600.00"));
        // Both ledgers list it: a credit on the customer's, a payment on account on the supplier's.
        call(get("/api/v1/customers/" + customer + "/ledger"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[?(@.docType == 'CONTRA')]").isNotEmpty());
        call(get("/api/v1/suppliers/" + supplier + "/ledger"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[?(@.docType == 'PAYMENT')]").isNotEmpty());
        call(get(BASE + "?kind=CONTRA&customerId=" + customer), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.enabled").value(true));

        // Another business sees none of it.
        setting(b, "party.contra_enabled", "true");
        call(get(BASE + "/" + id), b).andExpect(status().isNotFound());
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(post(BASE + "/" + id + "/reverse"), b, "{\"reason\":\"x\"}").andExpect(status().isNotFound());
        call(post(BASE + "/contra"), b, body).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNTING_CONTRA_NOT_LINKED"));
        call(get(BASE + "/contra-available?partyId=" + customer), b).andExpect(status().isNotFound());

        // A cashier may not issue or reverse one.
        String cashier = staffBearer(a, "CASHIER");
        mvc.perform(post(BASE + "/contra").header("Authorization", cashier).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(get(BASE).header("Authorization", cashier)).andExpect(status().isForbidden());

        // Reversal: a reason is needed, the mirror voucher is posted, the balance is free again, and it is final.
        call(post(BASE + "/" + id + "/reverse"), a, "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        call(post(BASE + "/" + id + "/reverse"), a, "{\"reason\":\"Entered twice\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED")).andExpect(jsonPath("$.reversalReason").value("Entered twice"));
        call(post(BASE + "/" + id + "/reverse"), a, "{\"reason\":\"Again\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_ADJUSTMENT_REVERSED"));
        assertThat(count(a, "select count(*) from voucher where voucher_type = 'CONTRA_REVERSAL'")).isEqualTo(1);
        call(get(BASE + "/contra-available?partyId=" + customer), a).andExpect(jsonPath("$.available").value("400.00"));
        // A reversed voucher leaves both ledgers.
        call(get("/api/v1/customers/" + customer + "/ledger"), a).andExpect(jsonPath("$.entries[?(@.docType == 'CONTRA')]").isEmpty());
        call(get("/api/v1/suppliers/" + supplier + "/ledger"), a).andExpect(jsonPath("$.entries[?(@.docType == 'PAYMENT')]").isEmpty());
    }

    @Test
    void anInterestNoteChargesOnlyWhatEarlierNotesHaveNotBilled() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "inta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "intb", "items-terms");
        Books books = books(a);
        series(a, books, "INN");
        UUID customer = party(a, "RETAILER", "Alpha Medicals");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update party set credit_days = 30, interest_pct = 12, interest_basis = 'SIMPLE_365' where id = ?", customer));
        invoice(a, books, customer, "INV/1", "2026-07-01", "400");   // due 07-31: 137 days late on 12-15, 400 x 12% x 137 / 365 = 18.02

        String body = "{\"customerId\":\"" + customer + "\",\"asOf\":\"2026-12-15\"}";
        call(post(BASE + "/interest-notes"), a, body).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_INTEREST_NOTE_OFF"));
        setting(a, "party.interest_note_enabled", "true");
        // The interest report has its own switch.
        call(post(BASE + "/interest-notes"), a, body).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORTING_INTEREST_OFF"));
        setting(a, "party.interest_enabled", "true");

        String made = call(post(BASE + "/interest-notes"), a, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("INTEREST_NOTE")).andExpect(jsonPath("$.amount").value("18.02"))
                .andExpect(jsonPath("$.interestPct").value("12")).andExpect(jsonPath("$.interestBasis").value("SIMPLE_365"))
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].docNo").value("INV/1"))
                .andExpect(jsonPath("$.lines[0].daysOverdue").value(137)).andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.startsWith("INN")))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        assertThat(count(a, "select count(*) from voucher where voucher_type = 'INTEREST_NOTE' and total = 18.02")).isEqualTo(1);
        assertThat(count(a, "select count(*) from voucher_entry e join ledger_account l on l.id = e.ledger_id "
                + "where e.side = 'CR' and l.system_code = 'INTEREST_RECEIVED'")).isEqualTo(1);

        // The note is a debit on the customer's ledger and open on the outstanding page, and carries no interest of its own.
        call(get("/api/v1/customers/" + customer + "/ledger"), a).andExpect(jsonPath("$.entries[?(@.docType == 'INTEREST_NOTE')]").isNotEmpty());
        call(get("/api/v1/customers/" + customer + "/outstanding?asOf=2026-12-15"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoices.length()").value(2));
        // The credit list counts the note as owed: 400 invoice + 18.02 interest.
        call(get("/api/v1/credit/customers?q=Alpha"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].outstanding").value("418.0200"));
        // The same interest is not billed twice.
        call(post(BASE + "/interest-notes"), a, body).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_INTEREST_NOTHING_NEW"));
        // Four more days add only the new interest: 400 x 12% x 141 / 365 = 18.54, less 18.02 already billed = 0.52.
        call(post(BASE + "/interest-notes"), a, "{\"customerId\":\"" + customer + "\",\"asOf\":\"2026-12-19\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("0.52"));

        // Another business sees none of it; a cashier may not issue or read.
        setting(b, "party.interest_note_enabled", "true");
        setting(b, "party.interest_enabled", "true");
        call(get(BASE + "/" + id), b).andExpect(status().isNotFound());
        call(post(BASE + "/interest-notes"), b, body).andExpect(status().isNotFound());
        String cashier = staffBearer(a, "CASHIER");
        mvc.perform(post(BASE + "/interest-notes").header("Authorization", cashier).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        // Reversing the first note frees its interest to be billed again; the second note (0.52) still stands, so 18.02 - 0.52 is due.
        call(post(BASE + "/" + id + "/reverse"), a, "{\"reason\":\"Customer disputed\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"));
        assertThat(count(a, "select count(*) from voucher where voucher_type = 'INTEREST_NOTE_REVERSAL'")).isEqualTo(1);
        call(post(BASE + "/interest-notes"), a, body).andExpect(status().isCreated()).andExpect(jsonPath("$.amount").value("17.50"));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who, String json) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private int count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void setting(SignedUp who, String key, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())", who.tenantId(), key, value));
    }

    private void gstin(SignedUp who, UUID party) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update party set gstin = '33ABCDE1234F1Z5' where id = ?", party));
    }

    private void series(SignedUp who, Books books, String docType) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 6, now(), now())""", Uuids.v7(), who.tenantId(), books.branch(), docType, books.fy(), docType));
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

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private void invoice(SignedUp who, Books books, UUID customer, String docNo, String date, String grand) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, 'POSTED', ?::numeric, ?::numeric, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), books.company(), books.fy(), docNo, date, customer, grand, grand,
                Timestamp.from(Instant.now())));
    }

    private void purchase(SignedUp who, Books books, UUID supplier, String docNo, String date, String grand) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, status, taxable_total, grand_total, posted_at,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, 'POSTED', ?::numeric, ?::numeric, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), books.fy(), docNo, date, supplier, "S-" + docNo, date, grand, grand,
                Timestamp.from(Instant.now())));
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
