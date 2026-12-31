package com.setupsworks.marunthagam.modules.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Account statements (/masters/customers/[id]/statement and the supplier twin, PTY-13) on PostgreSQL 17: the PDF carries the
 * ledger of the period, sending by email attaches it and by WhatsApp needs the party's opt-in, every attempt is recorded and
 * listed, permissions and the other business's 404 hold. The senders are fakes; synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class StatementIntegrationTest {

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
    WhatsAppSender whatsApp;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    private static String text(byte[] pdf) throws Exception {
        try (var doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc);
        }
    }

    @Test
    void theStatementPdfCarriesTheLedgerOfThePeriod() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stmtpdf", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "stmtpdf2", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Asha Medicals");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-07-01", "POSTED", "400");
        invoice(owner, books, books.branch(), customer, "INV/2", "2026-11-01", "POSTED", "200");
        creditNote(owner, books, books.branch(), customer, "CN/1", "2026-11-05", "POSTED", "ADJUST_OUTSTANDING", "50");

        byte[] pdf = mvc.perform(get("/api/v1/customers/" + customer + "/statement?from=2026-10-01&to=2026-12-15").header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("statement-Asha-Medicals-2026-10-01-2026-12-15.pdf")))
                .andReturn().getResponse().getContentAsByteArray();
        String t = text(pdf);
        assertThat(t).contains("Statement of account").contains("Asha Medicals").contains("Invoice INV/2").contains("Credit note CN/1")
                .contains("Opening balance: Rs 400.00 Dr").contains("Closing balance: Rs 550.00 Dr")
                .doesNotContain("INV/1");
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CUSTOMER' and action = 'EXPORT'")).isEqualTo(1);

        get1(owner, "/api/v1/customers/" + customer + "/statement?from=2026-12-15&to=2026-10-01").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_LEDGER_RANGE_INVALID"));
        get1(owner, "/api/v1/suppliers/" + customer + "/statement").andExpect(status().isNotFound());
        get1(other, "/api/v1/customers/" + customer + "/statement").andExpect(status().isNotFound());
        get1(other, "/api/v1/customers/" + customer + "/statement/channels").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/customers/" + customer + "/statement").header("Authorization", staffBearer(owner, "BILLING_OPERATOR")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/customers/" + customer + "/statement")).andExpect(status().isUnauthorized());
    }

    @Test
    void emailAttachesThePdfWhatsAppNeedsOptInAndEveryAttemptIsRecorded() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stmtsend", "items-terms");
        Books books = books(owner);
        UUID customer = party(owner, "CUSTOMER", "Beta Traders");
        invoice(owner, books, books.branch(), customer, "INV/1", "2026-12-01", "POSTED", "1000");
        String url = "/api/v1/customers/" + customer + "/statement";
        String body = "{\"channel\":\"EMAIL\",\"from\":\"2026-12-01\",\"to\":\"2026-12-15\"}";
        when(emailSender.enabled()).thenReturn(true);
        when(whatsApp.enabled()).thenReturn(true);

        // Nothing on record yet.
        post1(owner, url + "/send", body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STATEMENT_NO_EMAIL"));
        post1(owner, url + "/send", body.replace("EMAIL", "WHATSAPP")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STATEMENT_NO_PHONE"));
        post1(owner, url + "/send", body.replace("EMAIL", "FAX")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("STATEMENT_CHANNEL_INVALID"));

        contact(owner, customer, "beta@example.test");
        phone(owner, customer, "9876543210");
        get1(owner, url + "/channels").andExpect(status().isOk()).andExpect(jsonPath("$.email").value(true))
                .andExpect(jsonPath("$.hasEmail").value(true)).andExpect(jsonPath("$.whatsappOptIn").value(false))
                .andExpect(jsonPath("$.history.length()").value(0));

        post1(owner, url + "/send", body).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.recipient").value("b***@example.test"))
                .andExpect(jsonPath("$.closingAmount").value("1000.0000")).andExpect(jsonPath("$.closingSide").value("DR"));
        ArgumentCaptor<EmailSender.OutgoingEmail> sent = ArgumentCaptor.forClass(EmailSender.OutgoingEmail.class);
        verify(emailSender, org.mockito.Mockito.atLeastOnce()).send(sent.capture());
        var statement = sent.getAllValues().stream().filter(m -> !m.attachments().isEmpty()).toList();
        assertThat(statement).hasSize(1);
        assertThat(statement.get(0).to()).isEqualTo("beta@example.test");
        assertThat(statement.get(0).attachments()).hasSize(1);
        assertThat(text(statement.get(0).attachments().get(0).data())).contains("Beta Traders").contains("Invoice INV/1");

        // WhatsApp only to a party that agreed.
        post1(owner, url + "/send", body.replace("EMAIL", "WHATSAPP")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STATEMENT_WHATSAPP_NO_CONSENT"));
        optIn(owner, customer);
        post1(owner, url + "/send", body.replace("EMAIL", "WHATSAPP")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recipient").value("******3210"));
        ArgumentCaptor<WhatsAppSender.OutgoingWhatsApp> wa = ArgumentCaptor.forClass(WhatsAppSender.OutgoingWhatsApp.class);
        verify(whatsApp).send(wa.capture());
        assertThat(wa.getValue().to()).isEqualTo("+919876543210");
        assertThat(wa.getValue().parameters()).containsExactly("Beta Traders", "2026-12-01 to 2026-12-15", "Rs 1000.00 Dr");

        // A failing channel is refused and still recorded.
        doThrow(new IllegalStateException("provider down")).when(emailSender).send(any());
        post1(owner, url + "/send", body).andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("STATEMENT_SEND_FAILED"));
        get1(owner, url + "/channels").andExpect(jsonPath("$.history.length()").value(3))
                .andExpect(jsonPath("$.history[0].status").value("FAILED")).andExpect(jsonPath("$.history[1].channel").value("WHATSAPP"));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'CUSTOMER' and action = 'SEND'")).isEqualTo(3);
        assertThat(count(owner, "select count(*) from statement_send")).isEqualTo(3);

        // The record is append-only.
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update statement_send set status = 'SENT'")));

        // Permissions: the accountant may send, a billing operator may neither send nor see the history.
        when(emailSender.enabled()).thenReturn(true);
        org.mockito.Mockito.reset(emailSender);
        when(emailSender.enabled()).thenReturn(true);
        mvc.perform(post(url + "/send").header("Authorization", staffBearer(owner, "ACCOUNTANT")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mvc.perform(post(url + "/send").header("Authorization", staffBearer(owner, "BILLING_OPERATOR")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post(url + "/send").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
    }

    @Test
    void channelsAreOffWhenNothingIsSetUpAndASupplierStatementWorks() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "stmtsup", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "stmtsup2", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Gamma Pharma");
        opening(owner, supplier, "700", "CR");
        contact(owner, supplier, "gamma@example.test");
        when(emailSender.enabled()).thenReturn(false);
        get1(owner, "/api/v1/suppliers/" + supplier + "/statement/channels").andExpect(jsonPath("$.email").value(false))
                .andExpect(jsonPath("$.hasEmail").value(true));
        post1(owner, "/api/v1/suppliers/" + supplier + "/statement/send", "{\"channel\":\"EMAIL\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STATEMENT_CHANNEL_UNAVAILABLE"));
        byte[] pdf = mvc.perform(get("/api/v1/suppliers/" + supplier + "/statement").header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(text(pdf)).contains("Supplier: Gamma Pharma").contains("Closing balance: Rs 700.00 Cr");
        get1(other, "/api/v1/suppliers/" + supplier + "/statement").andExpect(status().isNotFound());
        post1(other, "/api/v1/suppliers/" + supplier + "/statement/send", "{\"channel\":\"EMAIL\"}").andExpect(status().isNotFound());
    }

    private ResultActions get1(SignedUp who, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", who.bearer()));
    }

    private ResultActions post1(SignedUp who, String url, String json) throws Exception {
        return mvc.perform(post(url).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void contact(SignedUp who, UUID party, String email) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party_contact (id, tenant_id, party_id, contact_type, person, email, mobile, created_at, updated_at)
                values (?, ?, ?, 'PRIMARY', 'Accounts', ?, '9123456780', now(), now())""", Uuids.v7(), who.tenantId(), party, email));
    }

    private void phone(SignedUp who, UUID party, String phone) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("update party set phone = ? where id = ?", phone, party));
    }

    private void optIn(SignedUp who, UUID party) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party_reminder_rule (tenant_id, party_id, days_before, via_in_app, via_whatsapp, whatsapp_opt_in,
                    created_at, updated_at)
                values (?, ?, '{3}', true, true, true, now(), now())""", who.tenantId(), party));
    }

    // ---------------------------------------------------------------- helpers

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
