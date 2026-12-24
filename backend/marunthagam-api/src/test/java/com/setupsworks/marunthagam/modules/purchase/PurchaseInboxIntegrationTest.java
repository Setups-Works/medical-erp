package com.setupsworks.marunthagam.modules.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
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
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Purchase inbox (/purchase/inbox, PUR-21) on PostgreSQL 17: the address, emails with CSV and PDF bills, drafting,
 * rate changes, the reasons a bill waits, permissions and tenant isolation. Synthetic data.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.purchase.inbox.domain=bills.example.test",
        "meno.purchase.inbox.secret=test-inbound-secret"
})
@AutoConfigureMockMvc
class PurchaseInboxIntegrationTest {

    private static final String INBOX = "/api/v1/purchase-inbox";
    private static final String MAIL = "/api/v1/public/purchase-inbox/mail";
    private static final String COLUMNS = "{\"columns\":{\"supplierCode\":\"Code\",\"batchNo\":\"Batch\","
            + "\"expiry\":\"Expiry\",\"qty\":\"Qty\",\"rate\":\"Rate\",\"mrp\":\"MRP\",\"invoiceNo\":\"Invoice\","
            + "\"invoiceDate\":\"Date\"},\"items\":[{\"supplierCode\":\"A1\",\"itemId\":\"%s\"}]}";

    @Test
    void anEmailedCsvBillWaitsForANewSenderThenDraftsByItselfAndFlagsTheRateChange() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pinba", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pinbb", "items-terms");
        UUID branch = books(a);
        books(b);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        call(put("/api/v1/purchase-import/mappings/" + supplier), a.bearer(), COLUMNS.formatted(item))
                .andExpect(status().isOk());
        call(get(INBOX), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.address").doesNotExist());
        String address = address(a, branch);

        send(address, "<m1@dist.test>", "bill.csv", csv("D-1", "100"), "wrong").andExpect(status().isNotFound());
        send("bills+" + "0".repeat(32) + "@bills.example.test", "<m1@dist.test>", "bill.csv", csv("D-1", "100"),
                "test-inbound-secret").andExpect(status().isNotFound());
        send(address, "<m1@dist.test>", "bill.csv", csv("D-1", "100"), "test-inbound-secret")
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.bills").value(1));
        // The same message delivered again is not kept twice.
        send(address, "<m1@dist.test>", "bill.csv", csv("D-1", "100"), "test-inbound-secret")
                .andExpect(jsonPath("$.bills").value(0));

        String list = call(get(INBOX + "/bills"), a.bearer(), null).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].status").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.items[0].sender").value("billing@dist.test"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(list, "$.items[0].id");

        // Another business sees nothing and can't touch it.
        call(get(INBOX + "/bills"), b.bearer(), null).andExpect(jsonPath("$.totalItems").value(0));
        call(get(INBOX + "/bills/" + id), b.bearer(), null).andExpect(status().isNotFound());
        call(get(INBOX + "/bills/" + id + "/file"), b.bearer(), null).andExpect(status().isNotFound());
        call(post(INBOX + "/bills/" + id + "/dismiss").header("If-Match", "\"0\""), b.bearer(), null)
                .andExpect(status().isNotFound());
        call(get(INBOX), staffBearer(a, "ACCOUNTANT"), null).andExpect(status().isForbidden());
        assertThat(call(get(INBOX + "/bills/" + id + "/file"), a.bearer(), null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).contains("D-1");

        String reviewed = call(post(INBOX + "/bills/" + id + "/review").header("If-Match", version(a, id)),
                a.bearer(), "{\"supplierId\":\"" + supplier + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFTED")).andExpect(jsonPath("$.invoiceNo").value("D-1"))
                .andReturn().getResponse().getContentAsString();
        String draft = JsonPath.read(reviewed, "$.purchaseInvoiceId");
        call(get("/api/v1/purchase-invoices/" + draft), a.bearer(), null).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.lines[0].expiry").value("12/2099"));
        call(post("/api/v1/purchase-invoices/" + draft + "/post").header("If-Match", "\"0\""), a.bearer(), null)
                .andExpect(status().isOk());

        // The sender is known now: the next bill drafts by itself, and the higher rate is flagged.
        send(address, "<m2@dist.test>", "bill2.csv", csv("D-2", "110"), "test-inbound-secret")
                .andExpect(status().isAccepted());
        call(get(INBOX + "/bills?status=DRAFTED"), a.bearer(), null).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].rateChanges[0].oldRate").value("100"))
                .andExpect(jsonPath("$.items[0].rateChanges[0].newRate").value("110"));

        // The same supplier invoice again is refused by purchase entry, and the bill says why.
        send(address, "<m3@dist.test>", "again.csv", csv("D-2", "110"), "test-inbound-secret")
                .andExpect(status().isAccepted());
        String waiting = call(get(INBOX + "/bills?status=NEEDS_REVIEW"), a.bearer(), null)
                .andExpect(jsonPath("$.items[0].reasons.length()").value(1)).andReturn().getResponse()
                .getContentAsString();
        String third = JsonPath.read(waiting, "$.items[0].id");
        call(post(INBOX + "/bills/" + third + "/dismiss").header("If-Match", version(a, third)), a.bearer(), null)
                .andExpect(jsonPath("$.status").value("DISMISSED"));
        call(post(INBOX + "/bills/" + third + "/dismiss").header("If-Match", version(a, third)), a.bearer(), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PURCHASE_INBOX_STATUS_CONFLICT"));

        // A new address stops the old one.
        call(put(INBOX), a.bearer(), "{\"branchId\":\"" + branch + "\",\"newAddress\":true}")
                .andExpect(status().isOk());
        send(address, "<m4@dist.test>", "bill.csv", csv("D-4", "100"), "test-inbound-secret")
                .andExpect(status().isNotFound());
    }

    @Test
    void anEmailedPdfBillIsReadAndUnknownLinesOrNoFileKeepItWaiting() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pinbc", "items-terms");
        UUID branch = books(a);
        UUID item = item(a, "MED1");
        UUID supplier = supplier(a, "Local Pharma", "33");
        call(put("/api/v1/purchase-import/mappings/" + supplier), a.bearer(),
                COLUMNS.formatted(item).replace(",\"invoiceNo\":\"Invoice\",\"invoiceDate\":\"Date\"", ""))
                .andExpect(status().isOk());
        String address = address(a, branch);
        send(address, "<p1@dist.test>", "bill.pdf", pdf(), "test-inbound-secret").andExpect(status().isAccepted());
        String list = call(get(INBOX + "/bills"), a.bearer(), null).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(list, "$.items[0].id");
        // A PDF's number and date are not in its table: the person types them, never guessed.
        call(post(INBOX + "/bills/" + id + "/review").header("If-Match", version(a, id)), a.bearer(),
                "{\"supplierId\":\"" + supplier + "\"}").andExpect(jsonPath("$.status").value("NEEDS_REVIEW"))
                .andExpect(jsonPath("$.reasons[0]").value("Enter the supplier's invoice number."));
        call(post(INBOX + "/bills/" + id + "/review").header("If-Match", version(a, id)), a.bearer(),
                "{\"supplierId\":\"" + supplier + "\",\"invoiceNo\":\"P-1\",\"invoiceDate\":\""
                        + LocalDate.now(ZoneId.of("Asia/Kolkata")) + "\"}")
                .andExpect(jsonPath("$.status").value("DRAFTED"));

        send(address, "<p2@dist.test>", "bill.csv", csv("D-9", "100").replace("A1,", "ZZ,"), "test-inbound-secret")
                .andExpect(status().isAccepted());
        call(get(INBOX + "/bills?status=NEEDS_REVIEW"), a.bearer(), null)
                .andExpect(jsonPath("$.items[0].reasons[0]").value(
                        "1 of 1 lines have no medicine yet. Match the supplier's codes in Purchase import."))
                .andExpect(jsonPath("$.items[0].purchaseInvoiceId").doesNotExist());

        send(address, "<p3@dist.test>", "note.txt", "hello", "test-inbound-secret").andExpect(status().isAccepted());
        call(get(INBOX + "/bills?status=NEEDS_REVIEW"), a.bearer(), null)
                .andExpect(jsonPath("$.items[0].hasFile").value(false))
                .andExpect(jsonPath("$.items[0].reasons[0]").value("No CSV or PDF was attached."));
        call(get(INBOX + "/bills?status=SHIPPED"), a.bearer(), null).andExpect(status().isBadRequest());
        call(put(INBOX), a.bearer(), "{\"branchId\":\"" + UUID.randomUUID() + "\"}").andExpect(status().isBadRequest());
    }

    private String address(SignedUp who, UUID branch) throws Exception {
        String saved = call(put(INBOX), who.bearer(), "{\"branchId\":\"" + branch + "\"}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String address = JsonPath.read(saved, "$.address");
        assertThat(address).matches("bills\\+[0-9a-f]{32}@bills\\.example\\.test");
        return address;
    }

    private String version(SignedUp who, String id) {
        return "\"" + one(who, "select version::text from purchase_inbox_bill where id = '" + id + "'") + "\"";
    }

    private static String csv(String number, String rate) {
        return "Code,Batch,Expiry,Qty,Rate,MRP,Invoice,Date\nA1,B1,12/99,10," + rate + ",150," + number + ","
                + LocalDate.now(ZoneId.of("Asia/Kolkata")) + "\n";
    }

    private static String pdf() throws Exception {
        try (PDDocument doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            String[][] rows = { { "Code", "Batch", "Expiry", "Qty", "Rate", "MRP" },
                    { "A1", "B7", "12/99", "5", "100", "150" } };
            try (var content = new PDPageContentStream(doc, page)) {
                for (int r = 0; r < rows.length; r++) {
                    for (int c = 0; c < rows[r].length; c++) {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                        content.newLineAtOffset(40 + c * 80, 700 - r * 20);
                        content.showText(rows[r][c]);
                        content.endText();
                    }
                }
            }
            doc.save(out);
            return out.toString(StandardCharsets.ISO_8859_1);
        }
    }

    /** One email with one attachment, as a mail provider would post it. */
    private ResultActions send(String to, String messageId, String fileName, String content, String secret)
            throws Exception {
        String mime = "From: Billing <billing@dist.test>\r\nTo: " + to + "\r\nSubject: Bill\r\nMessage-ID: " + messageId
                + "\r\nMIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=b\r\n\r\n--b\r\n"
                + "Content-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"" + fileName
                + "\"\r\nContent-Transfer-Encoding: base64\r\n\r\n"
                + Base64.getMimeEncoder().encodeToString(content.getBytes(StandardCharsets.ISO_8859_1))
                + "\r\n--b--\r\n";
        return mvc.perform(multipart(MAIL)
                .file(new MockMultipartFile("email", "mail.eml", "message/rfc822",
                        mime.getBytes(StandardCharsets.US_ASCII)))
                .header("X-Meno-Inbound-Secret", secret));
    }

    /** Company, one branch in state 33, a financial year and the purchase number series. */
    private UUID books(SignedUp who) throws Exception {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        sql(who, """
                insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                     state_code, created_at, updated_at)
                values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33',
                        now(), now())""", company, who.tenantId());
        sql(who, """
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                branch, who.tenantId(), company);
        UUID fy = Uuids.v7();
        sql(who, """
                insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                            created_at, updated_at)
                values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                fy, who.tenantId(), company);
        call(post("/api/v1/number-series"), who.bearer(),
                "{\"branchId\":\"" + branch + "\",\"docType\":\"PUR\",\"fyId\":\"" + fy
                        + "\",\"prefix\":\"PI\",\"padding\":5}").andExpect(status().isCreated());
        return branch;
    }

    private UUID item(SignedUp who, String code) {
        UUID tax = Uuids.v7();
        sql(who, """
                insert into tax_rate (id, tenant_id, rate, cess, valid_from, created_at, updated_at)
                values (?, ?, 12, 0, '2020-01-01', now(), now())""", tax, who.tenantId());
        UUID id = Uuids.v7();
        sql(who, """
                insert into item (id, tenant_id, code, name, tax_rate_id, created_at, updated_at)
                values (?, ?, ?, 'Test Tablet', ?, now(), now())""", id, who.tenantId(), code, tax);
        return id;
    }

    private UUID supplier(SignedUp who, String name, String state) {
        UUID id = Uuids.v7();
        String gstin = state == null ? null
                : state + "ABCDE" + String.format("%04d", Math.abs(name.hashCode()) % 10000) + "F1Z5";
        sql(who, """
                insert into party (id, tenant_id, party_type, name, gstin, state_code, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, ?, ?, now(), now())""", id, who.tenantId(), name, gstin, state);
        return id;
    }

    private void sql(SignedUp who, String statement, Object... args) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(statement, args));
    }

    private String one(SignedUp who, String statement) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(statement, String.class));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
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
