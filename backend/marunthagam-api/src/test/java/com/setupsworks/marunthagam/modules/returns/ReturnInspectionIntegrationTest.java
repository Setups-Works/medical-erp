package com.setupsworks.marunthagam.modules.returns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Return inspection (/return-inspections, RET-08) on PostgreSQL 17: the worklist with its tabs and counts, recording and
 * changing a result with If-Match, the restock mark, DRAFT-only, validation, the database CHECKs, permissions, the audit
 * trail and another tenant's data. No endpoint creates a return yet, so returns are inserted with SQL. Synthetic data
 * only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ReturnInspectionIntegrationTest {

    private static final String BASE = "/api/v1/return-inspections";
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
    void anEmptyTenantSeesTheEmptyWorklist() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rinsp-empty", "items-terms");
        books(owner);
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.summary.pending").value(0))
                .andExpect(jsonPath("$.summary.inspected").value(0));
    }

    @Test
    void worklistTabsCountsFiltersAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rinsp-main", "items-terms");
        Books books = books(owner);
        UUID asha = party(owner, "Asha Customer");
        UUID amox = item(owner, "Amoxicillin 250");
        UUID batch = batch(owner, books.branch(), amox, "AMX-01");
        UUID invoice = invoice(owner, books, asha, "INV/0001");
        LocalDate today = LocalDate.now();
        UUID draft = insertReturn(owner, books, "SR/0001", today.minusDays(1), invoice, asha, null, "DRAFT");
        UUID l1 = returnLine(owner, books, draft, 1, amox, batch, "Amoxicillin 250", "AMX-01");
        UUID l2 = returnLine(owner, books, draft, 2, amox, null, "Cough syrup", null);
        UUID posted = insertReturn(owner, books, "SR/0002", today.minusDays(5), null, null, "Ravi Walk-in", "POSTED");
        UUID l3 = returnLine(owner, books, posted, 1, amox, batch, "Amoxicillin 250", "AMX-01");
        UUID l4 = returnLine(owner, books, posted, 2, amox, null, "Gauze", null);
        // Pending (default): only the draft's two lines, in line order, with the batch expiry and invoice.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].lineId").value(l1.toString()))
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[0].returnNo").value("SR/0001"))
                .andExpect(jsonPath("$.items[0].salesInvoiceNo").value("INV/0001"))
                .andExpect(jsonPath("$.items[0].customerName").value("Asha Customer"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].batchNo").value("AMX-01"))
                .andExpect(jsonPath("$.items[0].batchExpiry").value(today.plusDays(400).toString()))
                .andExpect(jsonPath("$.items[0].qty").value("2.0000"))
                .andExpect(jsonPath("$.items[0].restockState").value("PENDING"))
                .andExpect(jsonPath("$.items[0].inspectionResult").doesNotExist())
                .andExpect(jsonPath("$.items[0].canInspect").value(true))
                .andExpect(jsonPath("$.items[1].lineId").value(l2.toString()))
                .andExpect(jsonPath("$.items[1].batchExpiry").doesNotExist())
                .andExpect(jsonPath("$.summary.pending").value(2)).andExpect(jsonPath("$.summary.inspected").value(0));
        // A posted return's lines are not listed until inspected.
        call(get(BASE + "?status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=INSPECTED"), owner).andExpect(jsonPath("$.totalItems").value(0));
        // Inspect l1 as DAMAGED with a note.
        call(post(BASE + "/lines/" + l1).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"DAMAGED\",\"note\":\"  Box crushed  \"}"), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.inspectionResult").value("DAMAGED"))
                .andExpect(jsonPath("$.restockState").value("NOT_SALEABLE"))
                .andExpect(jsonPath("$.inspectionNote").value("Box crushed"))
                .andExpect(jsonPath("$.inspectedAt").exists())
                .andExpect(jsonPath("$.inspectedBy").value(owner.userId().toString()))
                .andExpect(jsonPath("$.inspectedByName").isNotEmpty())
                .andExpect(jsonPath("$.version").value(1));
        call(get(BASE), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].lineId").value(l2.toString()))
                .andExpect(jsonPath("$.summary.pending").value(1)).andExpect(jsonPath("$.summary.inspected").value(1));
        call(get(BASE + "?status=inspected"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].lineId").value(l1.toString()));
        call(get(BASE + "?status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(2));
        // Changing the result needs the new version; SALEABLE flips the mark back, a blank note clears it.
        call(post(BASE + "/lines/" + l1).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"SALEABLE\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(BASE + "/lines/" + l1).contentType(JSON).header("If-Match", "\"1\"")
                .content("{\"result\":\"saleable\",\"note\":\"  \"}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.restockState").value("SALEABLE"))
                .andExpect(jsonPath("$.inspectionNote").doesNotExist()).andExpect(jsonPath("$.version").value(2));
        // The line of a posted return: inspected by SQL (a past decision), then it shows under INSPECTED, read only.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                update sales_return_line set inspection_result = 'EXPIRED', inspected_at = now(), inspected_by = ?,
                       restock_state = 'NOT_SALEABLE' where id = ?""", owner.userId(), l3));
        call(get(BASE + "?status=INSPECTED"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[?(@.lineId == '%s')].canInspect".formatted(l3)).value(false))
                .andExpect(jsonPath("$.items[?(@.lineId == '%s')].returnStatus".formatted(l3)).value("POSTED"))
                .andExpect(jsonPath("$.summary.pending").value(1));
        call(post(BASE + "/lines/" + l3).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"SALEABLE\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_NOT_DRAFT"));
        call(post(BASE + "/lines/" + l4).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"SALEABLE\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_NOT_DRAFT"));
        // Filters: text (return no, customer, invoice, medicine, batch), branch, dates.
        call(get(BASE + "?status=ALL&q=sr/0001"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=ALL&q=cough"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=ALL&q=asha"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=ALL&q=inv/0001"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?status=ALL&q=amx-01"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?branchId=" + books.branch()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?status=ALL&from=" + today.minusDays(2) + "&to=" + today), owner)
                .andExpect(jsonPath("$.totalItems").value(2));
        // Paging.
        call(get(BASE + "?status=ALL&size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(3));
        call(get(BASE + "?status=ALL&size=1&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "?page=2147483647&size=100"), owner).andExpect(status().isBadRequest());
        // Options.
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(3))
                .andExpect(jsonPath("$.results[0].code").value("SALEABLE"))
                .andExpect(jsonPath("$.results[1].restockState").value("NOT_SALEABLE"))
                .andExpect(jsonPath("$.results[2].label").value("Expired"))
                .andExpect(jsonPath("$.noteMaxLength").value(200))
                .andExpect(jsonPath("$.statuses.length()").value(3));
        // The audit trail has both writes, and stock was not touched.
        Integer audits = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'RETURN_INSPECTION' and entity_id = ?",
                Integer.class, l1.toString()));
        assertThat(audits).isEqualTo(2);
        Integer movements = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from inventory_movement", Integer.class));
        assertThat(movements).isZero();
    }

    @Test
    void validationErrorsAreFriendlyProblems() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rinsp-valid", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250");
        UUID draft = insertReturn(owner, books, "SR/0001", LocalDate.now(), null, null, "Walk-in", "DRAFT");
        UUID line = returnLine(owner, books, draft, 1, amox, null, "Amoxicillin 250", null);
        call(get(BASE + "?status=DONE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_STATUS_INVALID"));
        call(get(BASE + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_SEARCH_TOO_SHORT"));
        call(get(BASE + "?from=2026-05-02&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_DATE_RANGE_INVALID"));
        call(get(BASE + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_BRANCH_NOT_FOUND"));
        call(get(BASE + "?q=%20%20&status="), owner).andExpect(status().isOk());
        String path = BASE + "/lines/" + line;
        call(post(path).contentType(JSON).content("{\"result\":\"SALEABLE\"}"), owner)
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("COMMON_PRECONDITION_REQUIRED"));
        call(post(path).contentType(JSON).header("If-Match", "abc").content("{\"result\":\"SALEABLE\"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_IF_MATCH_INVALID"));
        call(post(path).contentType(JSON).header("If-Match", "\"0\"").content("{\"result\":\"BROKEN\"}"), owner)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_RESULT_INVALID"));
        call(post(path).contentType(JSON).header("If-Match", "\"0\"").content("{}"), owner)
                .andExpect(status().isBadRequest());
        call(post(path).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"DAMAGED\",\"note\":\"" + "x".repeat(201) + "\"}"), owner)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_NOTE_INVALID"));
        call(post(path).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"DAMAGED\",\"note\":\"" + "x".repeat(200) + "\"}"), owner)
                .andExpect(status().isOk());
        call(post(BASE + "/lines/" + UUID.randomUUID()).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"SALEABLE\"}"), owner)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_LINE_NOT_FOUND"));
    }

    @Test
    void databaseRulesHoldEvenWhenTheApplicationIsBypassed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rinsp-db", "items-terms");
        Books books = books(owner);
        UUID amox = item(owner, "Amoxicillin 250");
        UUID draft = insertReturn(owner, books, "SR/0001", LocalDate.now(), null, null, "Walk-in", "DRAFT");
        UUID line = returnLine(owner, books, draft, 1, amox, null, "Amoxicillin 250", null);
        // An unknown result, a result without time and person, a note without a result and a blank note are refused.
        assertRejected(owner, "update sales_return_line set inspection_result = 'BROKEN', inspected_at = now(), "
                + "inspected_by = ? where id = ?", owner.userId(), line);
        assertRejected(owner, "update sales_return_line set inspection_result = 'DAMAGED' where id = ? and ? is not null",
                line, owner.userId());
        assertRejected(owner, "update sales_return_line set inspected_at = now() where id = ? and ? is not null",
                line, owner.userId());
        assertRejected(owner, "update sales_return_line set inspection_note = 'x' where id = ? and ? is not null",
                line, owner.userId());
        assertRejected(owner, "update sales_return_line set inspection_result = 'DAMAGED', inspected_at = now(), "
                + "inspected_by = ?, inspection_note = '   ' where id = ?", owner.userId(), line);
        assertRejected(owner, "update sales_return_line set inspection_result = 'DAMAGED', inspected_at = now(), "
                + "inspected_by = ?, inspection_note = repeat('x', 201) where id = ?", owner.userId(), line);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                update sales_return_line set inspection_result = 'DAMAGED', inspected_at = now(), inspected_by = ?,
                       inspection_note = 'ok' where id = ?""", owner.userId(), line));
    }

    @Test
    void anotherTenantNeverSeesOrChangesALine() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rinsp-a", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "rinsp-b", "items-terms");
        Books booksA = books(a);
        Books booksB = books(b);
        UUID itemA = item(a, "Tenant A Medicine");
        UUID itemB = item(b, "Tenant B Medicine");
        UUID lineA = returnLine(a, booksA, insertReturn(a, booksA, "SR/0001", LocalDate.now(), null, null, "A Walk-in",
                "DRAFT"), 1, itemA, null, "Tenant A Medicine", null);
        UUID lineB = returnLine(b, booksB, insertReturn(b, booksB, "SR/0001", LocalDate.now(), null, null, "B Walk-in",
                "DRAFT"), 1, itemB, null, "Tenant B Medicine", null);
        // B can't change A's line: the same 404 as for an id that never existed, and A's line stays as it was.
        call(post(BASE + "/lines/" + lineA).contentType(JSON).header("If-Match", "\"0\"")
                .content("{\"result\":\"DAMAGED\"}"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RETURNS_INSPECTION_LINE_NOT_FOUND"));
        // The list shows only the caller's own lines; A's branch id is unknown to B.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].lineId").value(lineB.toString()))
                .andExpect(jsonPath("$.summary.pending").value(1));
        call(get(BASE + "?branchId=" + booksA.branch()), b).andExpect(status().isNotFound());
        call(get(BASE + "?q=Tenant A"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].inspectionResult").doesNotExist())
                .andExpect(jsonPath("$.items[0].lineId").value(lineA.toString()));
    }

    @Test
    void permissionsViewManageAndNoAccess() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rinsp-perm", "items-terms");
        Books books = books(a);
        UUID amox = item(a, "Amoxicillin 250");
        UUID draft = insertReturn(a, books, "SR/0001", LocalDate.now(), null, null, "Walk-in", "DRAFT");
        UUID line = returnLine(a, books, draft, 1, amox, null, "Amoxicillin 250", null);
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/options")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/lines/" + line).contentType(JSON).content("{\"result\":\"SALEABLE\"}"))
                .andExpect(status().isUnauthorized());
        // OWNER, BRANCH_MANAGER, INVENTORY_MANAGER and PHARMACIST can see and save (PAGES.md: OW BM IM PH).
        call(get(BASE), a).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isOk());
        }
        String im = staff(a, "INVENTORY_MANAGER", books.branch());
        String saved = mvc.perform(post(BASE + "/lines/" + line).header("Authorization", im).contentType(JSON)
                .header("If-Match", "\"0\"").content("{\"result\":\"SALEABLE\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(saved, "$.version")).isEqualTo(1);
        // Everyone else is refused, on every endpoint.
        for (String role : new String[] { "ACCOUNTANT", "BILLING_OPERATOR" }) {
            String bearer = staff(a, role, books.branch());
            mvc.perform(get(BASE).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(BASE + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(BASE + "/lines/" + line).header("Authorization", bearer).contentType(JSON)
                    .header("If-Match", "\"1\"").content("{\"result\":\"DAMAGED\"}")).andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void assertRejected(SignedUp who, String sql, Object... args) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, args)))
                .as(sql).isInstanceOf(DataIntegrityViolationException.class);
    }

    private UUID insertReturn(SignedUp who, Books books, String returnNo, LocalDate date, UUID invoice, UUID party,
            String customerName, String status) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        boolean posted = "POSTED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, sales_invoice_id,
                                          party_id, customer_name, reason_code, status, posted_at, created_at,
                                          updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DAMAGED', ?, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.fy(), returnNo, java.sql.Date.valueOf(date), invoice, party,
                customerName, status, posted ? now : null, now, now));
        return id;
    }

    private UUID returnLine(SignedUp who, Books books, UUID returnId, int lineNo, UUID item, UUID batch,
            String itemName, String batchNo) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, item_id, item_name,
                                               batch_id, batch_no, qty, rate, gst_rate, taxable, line_total,
                                               created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, 2, 10, 12, 20, 22.4, ?, ?)""",
                id, who.tenantId(), books.branch(), returnId, lineNo, item, itemName, batch, batchNo, now, now));
        return id;
    }

    private UUID batch(SignedUp who, UUID branch, UUID item, String batchNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at, updated_at)
                values (?, ?, ?, ?, ?, current_date + 400, 50, now(), now())""", id, who.tenantId(), branch, item,
                batchNo));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID party, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                                           status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, current_date, ?, 'POSTED', 200, now(), now(), now())""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, party));
        return id;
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
                    values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, true, now(), now())""",
                id, who.tenantId(), name));
        return id;
    }

    private String staff(SignedUp owner, String role, UUID... branches) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(
                owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role),
                Instant.now())));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            for (UUID b : List.of(branches)) {
                jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                        user.getId(), owner.tenantId(), b);
            }
            return null;
        });
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
