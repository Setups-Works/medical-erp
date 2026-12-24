package com.setupsworks.marunthagam.modules.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * CSV downloads of the sales, discount and batch-wise sales reports (/api/v1/reports/.../export, RPT-16) on
 * PostgreSQL 17: file name, header, rows, filters, validation, the audit entry, permissions and cross-tenant isolation.
 * Invoices are inserted directly because nothing creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.reporting.export.max-rows=2",
        "meno.reporting.export.batch-size=1"
})
@AutoConfigureMockMvc
class SalesReportExportIntegrationTest {

    private static final String SALES = "/api/v1/reports/sales/export";
    private static final String DISCOUNTS = "/api/v1/reports/discounts/export";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void salesItemsFileHasHeaderRowsAndFilters() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "xsalesitems", "items-terms");
        Books b = books(owner);
        UUID para = item(owner, "PARA500", "=Paracetamol, 500");
        UUID amox = item(owner, "AMOX250", "Amoxicillin 250");
        UUID inv1 = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", null, null, "100", "0", null);
        line(owner, b.branch(), inv1, 1, para, "PB-01", "2027-03-31", "10", "2", "10", "0");
        UUID inv2 = invoice(owner, b, b.branch(), "INV-2", "2026-06-15", "POSTED", null, null, "100", "0", null);
        line(owner, b.branch(), inv2, 1, amox, "AB-07", "2027-01-31", "1", "0", "10", "0");
        UUID inv3 = invoice(owner, b, b.branch(), "INV-3", "2026-06-16", "DRAFT", null, null, "100", "0", null);
        line(owner, b.branch(), inv3, 1, amox, "AB-07", "2027-01-31", "50", "0", "10", "0");

        var res = call(get(SALES + "/items"), owner).andExpect(status().isOk());
        assertThat(res.andReturn().getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"sales-items-\\d{8}\\.csv\"");
        List<String> lines = lines(res);
        assertThat(lines).hasSize(3);
        assertThat(lines.get(0)).isEqualTo("Medicine code,Medicine,Quantity,Free quantity,Invoices,Taxable,Total");
        // Biggest taxable first; the formula-looking name is neutralised and its comma quoted; the draft is not counted.
        assertThat(lines.get(1)).startsWith("PARA500,\"'=Paracetamol, 500\",10.0000,2.0000,1,");
        assertThat(lines(call(get(SALES + "/items?q=amox"), owner).andExpect(status().isOk()))).hasSize(2);
        assertThat(lines(call(get(SALES + "/items?to=2026-05-31"), owner).andExpect(status().isOk()))).hasSize(2);
        assertThat(lines(call(get(SALES + "/items?branchId=" + b.branch2()), owner).andExpect(status().isOk())))
                .hasSize(1);
        call(get(SALES + "/items?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(SALES + "/items?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
    }

    @Test
    void discountFilesByMedicineAndUser() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "xdisc", "items-terms");
        Books b = books(owner);
        UUID para = item(owner, "PARA500", "Paracetamol 500");
        UUID asha = staffId(owner, "Asha Kumar");
        UUID inv1 = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", null, null, "200", "20", asha);
        line(owner, b.branch(), inv1, 1, para, null, null, "10", "0", "10", "10");
        UUID inv2 = invoice(owner, b, b.branch(), "INV-2", "2026-05-11", "CANCELLED", null, null, "200", "50", asha);
        line(owner, b.branch(), inv2, 1, para, null, null, "10", "0", "10", "50");

        List<String> items = lines(call(get(DISCOUNTS + "/items"), owner).andExpect(status().isOk()));
        assertThat(items).containsExactly("Medicine code,Medicine,Lines,Invoices,Gross,Discount,Discount %",
                "PARA500,Paracetamol 500,1,1,100.0000,10.0000,10.00");
        List<String> users = lines(call(get(DISCOUNTS + "/users"), owner).andExpect(status().isOk()));
        assertThat(users).containsExactly("User,Invoices,Gross,Discount,Discount %",
                "Asha Kumar,1,200.0000,20.0000,10.00");
        call(get(DISCOUNTS + "/users?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
    }

    @Test
    void batchFilesAndRecallList() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "xbatch", "items-terms");
        Books b = books(owner);
        UUID para = item(owner, "PARA500", "Paracetamol 500");
        UUID ravi = party(owner, "Ravi Medicals");
        UUID inv1 = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", ravi, null, "0", "0", null);
        line(owner, b.branch(), inv1, 1, para, "PB-01", "2027-03-31", "10", "2", "10", "0");
        UUID inv2 = invoice(owner, b, b.branch2(), "INV-2", "2026-06-15", "POSTED", null, "Walk-in Meena", "0", "0",
                null);
        line(owner, b.branch2(), inv2, 1, para, "pb-01", "2027-03-31", "3", "0", "10", "0");

        List<String> batches = lines(call(get(SALES + "/batches"), owner).andExpect(status().isOk()));
        // One batch across both branches and both letter cases (which spelling shows is not defined).
        assertThat(batches).hasSize(2);
        assertThat(batches.get(0)).isEqualTo("Medicine code,Medicine,Batch,Expiry date,Quantity,Free quantity,Invoices,"
                + "Last sold on");
        assertThat(batches.get(1).toUpperCase()).isEqualTo(
                "PARA500,PARACETAMOL 500,PB-01,2027-03-31,13.0000,2.0000,2,2026-06-15");
        var res = call(get(SALES + "/batches/recipients").param("itemId", para.toString()).param("batchNo", "PB-01"),
                owner).andExpect(status().isOk());
        assertThat(res.andReturn().getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"batch-recipients-\\d{8}\\.csv\"");
        List<String> recipients = lines(res);
        assertThat(recipients.get(0)).isEqualTo(
                "Invoice no,Invoice date,Branch,Customer,Customer GSTIN,Quantity,Free quantity");
        assertThat(recipients.get(1)).isEqualTo("INV-2,2026-06-15,Second shop,Walk-in Meena,,3.0000,0.0000");
        assertThat(recipients.get(2)).isEqualTo("INV-1,2026-05-10,Main shop,Ravi Medicals,,10.0000,2.0000");
        call(get(SALES + "/batches/recipients").param("itemId", para.toString()).param("batchNo", " "), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_BATCH_NO_INVALID"));
        call(get(SALES + "/batches/recipients").param("batchNo", "PB-01"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void rowCapAndAudit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "xaudit", "items-terms");
        Books b = books(owner);
        for (int i = 1; i <= 3; i++) {
            UUID item = item(owner, "ITEM" + i, "Medicine " + i);
            UUID inv = invoice(owner, b, b.branch(), "INV-" + i, "2026-05-1" + i, "POSTED", null, null, "0", "0", null);
            line(owner, b.branch(), inv, 1, item, "B" + i, "2027-03-31", "1", "0", "10", "0");
        }
        // 3 rows against a cap of 2: refused before any byte, and a refused download leaves no audit entry.
        call(get(SALES + "/items"), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORTING_EXPORT_TOO_LARGE"));
        assertThat(exportEntries(owner)).isZero();
        call(get(SALES + "/items?q=medicine 1"), owner).andExpect(status().isOk());
        call(get(SALES + "/batches?q=B2"), owner).andExpect(status().isOk());
        assertThat(exportEntries(owner)).isEqualTo(2);
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "xpermsa", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "xpermsb", "items-terms");
        Books books = books(a);
        UUID para = item(a, "PARA500", "Paracetamol 500");
        UUID asha = staffId(a, "Asha Kumar");
        UUID inv = invoice(a, books, books.branch(), "INV-1", "2026-05-10", "POSTED", null, "Someone", "100", "10",
                asha);
        line(a, books.branch(), inv, 1, para, "PB-01", "2027-03-31", "10", "0", "10", "10");

        String[][] endpoints = { { SALES + "/items" }, { DISCOUNTS + "/items" }, { DISCOUNTS + "/users" },
                { SALES + "/batches" } };
        for (String[] e : endpoints) {
            assertThat(lines(call(get(e[0]), a).andExpect(status().isOk()))).hasSize(2);
            // Cross-tenant: another business gets only the header, even naming A's branch.
            assertThat(lines(call(get(e[0] + "?branchId=" + books.branch()), other).andExpect(status().isOk())))
                    .hasSize(1);
            mvc.perform(get(e[0])).andExpect(status().isUnauthorized());
        }
        assertThat(lines(call(get(SALES + "/batches/recipients").param("itemId", para.toString())
                .param("batchNo", "PB-01"), other).andExpect(status().isOk()))).hasSize(1);

        // Sales and batch: BM and IM. Discount: BM only (owner aside). Nobody else.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(SALES + "/items").header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(SALES + "/batches").header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(SALES + "/batches/recipients").param("itemId", para.toString()).param("batchNo", "PB-01")
                    .header("Authorization", bearer)).andExpect(status().isOk());
        }
        mvc.perform(get(DISCOUNTS + "/items").header("Authorization", staffBearer(a, "BRANCH_MANAGER")))
                .andExpect(status().isOk());
        mvc.perform(get(DISCOUNTS + "/users").header("Authorization", staffBearer(a, "BRANCH_MANAGER")))
                .andExpect(status().isOk());
        mvc.perform(get(DISCOUNTS + "/items").header("Authorization", staffBearer(a, "INVENTORY_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            for (String[] e : endpoints) {
                mvc.perform(get(e[0]).header("Authorization", bearer)).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            }
        }
    }

    private int exportEntries(SignedUp owner) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and action = 'EXPORT' and entity_type = 'REPORT'",
                Integer.class, owner.tenantId()));
    }

    /** Lines of the file after the byte-order mark. */
    private List<String> lines(ResultActions result) throws Exception {
        String csv = new String(result.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        return List.of(csv.substring(1).split("\r\n"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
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

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, '3004', true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status, UUID party,
            String customerName, String gross, String discount, UUID by) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, status, gross_total, discount_total, taxable_total, cgst_total, sgst_total,
                    round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_by, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?::numeric, ?::numeric, 0, 0, 0, 0, 0, ?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, party, customerName, status,
                gross, discount, draft ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Returned by the customer" : null, by));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String batchNo, String expiry,
            String qty, String free, String rate, String discount) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_no,
                    expiry_date, qty, free_qty, rate, discount, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'snapshot', ?, ?::date, ?::numeric, ?::numeric, ?::numeric, ?::numeric, 5,
                    ?::numeric * ?::numeric, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, batchNo, expiry, qty, free, rate, discount,
                qty, rate));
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

    private UUID staffId(SignedUp owner, String name) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                UUID.randomUUID() + "@staff.test", passwordEncoder.encode("staff-pass-12345"), name, Set.of("PHARMACIST"),
                Instant.now())).getId());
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
