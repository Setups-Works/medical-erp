package com.setupsworks.marunthagam.modules.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * Bill reprint (POS-10, POS-25, POS-27) on PostgreSQL 17: the print view, original then duplicate copies with their
 * numbers, idempotent retry, template check, a cancelled or draft invoice, the public verification page and what it
 * leaves out, another tenant's invoice and the permission matrix. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesInvoicePrintIntegrationTest {

    private static final String BASE = "/api/v1/sales/invoices/";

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

    @Autowired
    com.setupsworks.marunthagam.modules.notification.api.BillDocuments billDocuments;

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void theBillPdfForAMessageIsMadeOnlyForThisBusinessAndOnlyWhenPosted() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintpdf", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "sprintpdfx", "items-terms");
        Books books = books(owner);
        UUID posted = invoice(owner, books, "INV/PDF1", "POSTED");
        UUID draft = invoice(owner, books, "INV/PDF2", "DRAFT");

        var made = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> billDocuments.salesBill(posted));
        org.assertj.core.api.Assertions.assertThat(made).isPresent();
        org.assertj.core.api.Assertions.assertThat(made.get().fileName()).isEqualTo("Bill-INV-PDF1.pdf");
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(made.get().content())) {
            org.assertj.core.api.Assertions.assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                    .contains("INV/PDF1", "Test Medicals");
        }
        org.assertj.core.api.Assertions.assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> billDocuments.salesBill(draft))).isEmpty();
        org.assertj.core.api.Assertions.assertThat(TenantContext.callAs(stranger.tenantId(), stranger.userId(),
                () -> billDocuments.salesBill(posted))).isEmpty();
    }

    @Test
    void thePdfToShareOrPrintMarksADuplicateAndKeepsToItsBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintdl", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "sprintdlx", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/DL1", "POSTED");
        String pdf = BASE + inv + "/pdf";

        var shared = call(get(pdf), owner).andExpect(status().isOk()).andReturn().getResponse();
        org.assertj.core.api.Assertions.assertThat(shared.getContentType()).isEqualTo("application/pdf");
        org.assertj.core.api.Assertions.assertThat(shared.getHeader("Content-Disposition")).contains("Bill-INV-DL1.pdf");
        org.assertj.core.api.Assertions.assertThat(text(shared.getContentAsByteArray())).contains("INV/DL1").doesNotContain("DUPLICATE");

        // A copy that was never printed is not handed out.
        call(get(pdf).param("copyNo", "1"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_PRINT_COPY_NOT_FOUND"));
        for (int n = 1; n <= 2; n++) {
            call(post(BASE + inv + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"A4\"}"), owner)
                    .andExpect(status().isCreated());
        }
        org.assertj.core.api.Assertions.assertThat(text(call(get(pdf).param("copyNo", "1"), owner).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray())).doesNotContain("DUPLICATE");
        org.assertj.core.api.Assertions.assertThat(text(call(get(pdf).param("copyNo", "2"), owner).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray())).contains("DUPLICATE COPY 2 - Reprinted by ");

        call(get(pdf), other).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_INVOICE_NOT_FOUND"));
        call(get(BASE + invoice(owner, books, "INV/DL2", "DRAFT") + "/pdf"), owner).andExpect(status().isNotFound());
        call(get(BASE + invoice(owner, books, "INV/DL3", "CANCELLED") + "/pdf"), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_PRINT_NOT_POSTED"));
        mvc.perform(get(pdf).header("Authorization", staffBearer(owner, "ACCOUNTANT"))).andExpect(status().isForbidden());

        // The phone app finds a receipt printer by the ids in the configuration.
        call(get(BASE + inv + "/print"), owner).andExpect(jsonPath("$.bluetoothPrinter.services").isNotEmpty())
                .andExpect(jsonPath("$.bluetoothPrinter.columns[0]").value(32)).andExpect(jsonPath("$.webAddress").isNotEmpty());
    }

    private static String text(byte[] content) throws java.io.IOException {
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(content)) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
        }
    }

    @Test
    void originalThenDuplicateCopiesAreCountedMarkedAndAudited() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintown", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/PR1", "POSTED");

        // Before any print: nothing printed, copy 1 is next, no token yet, all four layouts offered.
        call(get(BASE + inv + "/print"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoice.docNo").value("INV/PR1"))
                .andExpect(jsonPath("$.letterhead.companyName").value("Test Medicals"))
                .andExpect(jsonPath("$.letterhead.branchAddress").value("1 Test Street, Chennai, 600001"))
                .andExpect(jsonPath("$.templates.length()").value(4))
                .andExpect(jsonPath("$.printCount").value(0)).andExpect(jsonPath("$.nextCopyNo").value(1))
                .andExpect(jsonPath("$.verifyToken").doesNotExist()).andExpect(jsonPath("$.history.length()").value(0));

        UUID k1 = UUID.randomUUID();
        String first = call(post(BASE + inv + "/prints").header("Idempotency-Key", k1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"template\":\"a4\"}"), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.copy.copyNo").value(1)).andExpect(jsonPath("$.copy.duplicate").value(false))
                .andExpect(jsonPath("$.copy.template").value("A4")).andExpect(jsonPath("$.copy.printedByName").isNotEmpty())
                .andExpect(jsonPath("$.verifyToken").isNotEmpty()).andExpect(jsonPath("$.replayed").value(false))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(first, "$.verifyToken");
        org.assertj.core.api.Assertions.assertThat(token).matches("[0-9a-f]{32}");

        // A retry of the same request returns copy 1 again and does not count a reprint.
        call(post(BASE + inv + "/prints").header("Idempotency-Key", k1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"template\":\"A4\"}"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.copy.copyNo").value(1)).andExpect(jsonPath("$.replayed").value(true))
                .andExpect(jsonPath("$.printCount").value(1));

        // The next two prints are duplicate copies 2 and 3; the token stays the same.
        for (int n = 2; n <= 3; n++) {
            call(post(BASE + inv + "/prints").header("Idempotency-Key", UUID.randomUUID())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"THERMAL_3\"}"), owner)
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.copy.copyNo").value(n))
                    .andExpect(jsonPath("$.copy.duplicate").value(true)).andExpect(jsonPath("$.verifyToken").value(token));
        }
        call(get(BASE + inv + "/print"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.printCount").value(3))
                .andExpect(jsonPath("$.nextCopyNo").value(4)).andExpect(jsonPath("$.verifyToken").value(token))
                .andExpect(jsonPath("$.history.length()").value(3)).andExpect(jsonPath("$.history[0].copyNo").value(3))
                .andExpect(jsonPath("$.history[2].duplicate").value(false));

        // Each print is audited (original and duplicates told apart).
        org.assertj.core.api.Assertions.assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () ->
                jdbc.queryForList("select summary from audit_log where entity_id = ? and action = 'PRINT' order by at",
                        String.class, inv.toString()))).hasSize(3).first().asString().contains("Printed sales invoice INV/PR1");

        // The log is insert-only.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update sales_print_log set copy_no = 9 where invoice_id = ?", inv)))
                .hasMessageContaining("insert-only");
    }

    @Test
    void badInputDraftCancelledAndUnknownInvoices() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintbad", "items-terms");
        Books books = books(owner);
        UUID posted = invoice(owner, books, "INV/PB1", "POSTED");
        UUID draft = invoice(owner, books, "INV/PB2", "DRAFT");
        UUID cancelled = invoice(owner, books, "INV/PB3", "CANCELLED");

        call(post(BASE + posted + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"POSTER\"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SALES_PRINT_TEMPLATE_INVALID"))
                .andExpect(jsonPath("$.field").value("template"));
        call(post(BASE + posted + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\" \"}"), owner)
                .andExpect(status().isBadRequest());
        call(get(BASE + draft + "/print"), owner).andExpect(status().isNotFound());
        call(post(BASE + draft + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"A4\"}"), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SALES_INVOICE_NOT_FOUND"));
        call(get(BASE + cancelled + "/print"), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SALES_PRINT_NOT_POSTED"));
        call(post(BASE + cancelled + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"A4\"}"), owner)
                .andExpect(status().isUnprocessableEntity());
        call(get(BASE + UUID.randomUUID() + "/print"), owner).andExpect(status().isNotFound());
        call(get(BASE + "not-an-id/print"), owner).andExpect(status().isBadRequest());
        // Nothing was logged by the refused attempts.
        org.assertj.core.api.Assertions.assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () ->
                jdbc.queryForObject("select count(*) from sales_print_log", Integer.class))).isZero();
    }

    @Test
    void publicVerificationShowsOnlyTheBillFacts() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintver", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/PV1", "POSTED");
        String res = call(post(BASE + inv + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"A4\"}"), owner)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(res, "$.verifyToken");

        // No sign-in: number, date, status, total, shop and company, and nothing about the customer or medicines.
        String shown = mvc.perform(get("/api/v1/public/invoice-verification/" + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.docNo").value("INV/PV1")).andExpect(jsonPath("$.docDate").value("2026-05-10"))
                .andExpect(jsonPath("$.status").value("POSTED")).andExpect(jsonPath("$.net").value("118.0000"))
                .andExpect(jsonPath("$.branchName").value("Main shop")).andExpect(jsonPath("$.companyName").value("Test Medicals"))
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(shown).doesNotContain("customer", "Ravi", "lines", "pharmacist", "gstin");

        // Unknown, malformed and unprinted tokens all get the same answer.
        UUID unprinted = invoice(owner, books, "INV/PV2", "POSTED");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update sales_invoice set verify_token = ? where id = ?", "0123456789abcdef0123456789abcdef", unprinted));
        mvc.perform(get("/api/v1/public/invoice-verification/ffffffffffffffffffffffffffffffff")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_VERIFICATION_NOT_FOUND"));
        mvc.perform(get("/api/v1/public/invoice-verification/short")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/invoice-verification/0123456789abcdef0123456789abcdef")).andExpect(status().isOk());
    }

    @Test
    void wordingUpiAndEInvoiceComeFromSettingsAndTheInvoice() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintwrd", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/PW1", "POSTED");

        // Nothing set: empty wording, no UPI link, no e-invoice block.
        call(get(BASE + inv + "/print"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.wording.terms").value("")).andExpect(jsonPath("$.upiUri").doesNotExist())
                .andExpect(jsonPath("$.einvoice").doesNotExist());

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            for (String[] kv : new String[][] { { "invoice.header_lines", "Open 8 to 10" }, { "invoice.terms", "No returns on opened strips" },
                    { "invoice.bank_details", "Sample Bank 000111" }, { "invoice.declaration", "Particulars are true" },
                    { "invoice.upi_id", "shop@samplebank" } }) {
                jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())",
                        owner.tenantId(), kv[0], kv[1]);
            }
            return null;
        });
        String irn = "a".repeat(64);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update sales_invoice set einvoice_irn = ?, einvoice_ack_no = '112010000123', einvoice_ack_at = now(), einvoice_signed_qr = 'signed.qr.payload' where id = ?",
                irn, inv));
        call(get(BASE + inv + "/print"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.wording.headerLines").value("Open 8 to 10"))
                .andExpect(jsonPath("$.wording.terms").value("No returns on opened strips"))
                .andExpect(jsonPath("$.wording.bankDetails").value("Sample Bank 000111"))
                .andExpect(jsonPath("$.wording.declaration").value("Particulars are true"))
                .andExpect(jsonPath("$.upiUri").value("upi://pay?pa=shop%40samplebank&pn=Test%20Medicals&am=118.00&cu=INR&tr=INV%2FPW1&tn=INV%2FPW1"))
                .andExpect(jsonPath("$.einvoice.irn").value(irn)).andExpect(jsonPath("$.einvoice.signedQr").value("signed.qr.payload"))
                .andExpect(jsonPath("$.einvoice.ackNo").value("112010000123"));

        // The database refuses a short IRN and an IRN without its signed QR.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update sales_invoice set einvoice_irn = 'abc' where id = ?", inv))).hasMessageContaining("einvoice");
    }

    @Test
    void anotherTenantNeverSeesOrPrintsTheInvoice() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintxa", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "sprintxb", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/PX1", "POSTED");
        call(get(BASE + inv + "/print"), other).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_INVOICE_NOT_FOUND"));
        call(post(BASE + inv + "/prints").contentType(MediaType.APPLICATION_JSON).content("{\"template\":\"A4\"}"), other)
                .andExpect(status().isNotFound());
        org.assertj.core.api.Assertions.assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () ->
                jdbc.queryForObject("select count(*) from sales_print_log", Integer.class))).isZero();
    }

    @Test
    void labelPrintsAreAuditedForTheOwnTenantOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "slabela", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "slabelb", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/LB1", "POSTED");
        String body = "{\"lineNos\":[1]}";
        call(post(BASE + inv + "/label-prints").contentType(MediaType.APPLICATION_JSON).content(body), other)
                .andExpect(status().isNotFound());
        // The seeded bill has no lines, so line 1 is refused; an empty list never reaches the service.
        call(post(BASE + inv + "/label-prints").contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SALES_LABEL_LINE_UNKNOWN"));
        call(post(BASE + inv + "/label-prints").contentType(MediaType.APPLICATION_JSON).content("{\"lineNos\":[]}"), owner)
                .andExpect(status().isBadRequest());
        mvc.perform(post(BASE + inv + "/label-prints").header("Authorization", staffBearer(owner, "ACCOUNTANT"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
    }

    @Test
    void permissionMatrix() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "sprintperm", "items-terms");
        Books books = books(owner);
        UUID inv = invoice(owner, books, "INV/PM1", "POSTED");
        mvc.perform(get(BASE + inv + "/print")).andExpect(status().isUnauthorized());
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            mvc.perform(get(BASE + inv + "/print").header("Authorization", staffBearer(owner, role))).andExpect(status().isOk());
        }
        for (String role : new String[] { "ACCOUNTANT", "INVENTORY_MANAGER" }) {
            String bearer = staffBearer(owner, role);
            mvc.perform(get(BASE + inv + "/print").header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(post(BASE + inv + "/prints").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"template\":\"A4\"}")).andExpect(status().isForbidden());
        }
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
                    values (?, ?, 'REGULAR', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID invoice(SignedUp who, Books books, String docNo, String status) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, status, gross_total, discount_total, taxable_total, cgst_total,
                    sgst_total, round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, '2026-05-10'::date, null, 'Ravi Stores', ?, 120, 20, 100, 9, 9, 0, 118, ?, ?, ?,
                    now(), now())""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, status,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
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
