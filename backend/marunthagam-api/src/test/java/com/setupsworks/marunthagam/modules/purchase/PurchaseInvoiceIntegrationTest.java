package com.setupsworks.marunthagam.modules.purchase;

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
 * Purchase invoices list (/purchase/invoices, PUR-02) on PostgreSQL 17: the shape, every filter, paging, newest first,
 * search, validation, another tenant's data and the permission matrix. Invoices are inserted directly because nothing
 * creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PurchaseInvoiceIntegrationTest {

    private static final String BASE = "/api/v1/purchase-invoices";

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

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void listShapeFiltersPagingAndOrder() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pinvown", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma");
        // alpha: April posted at the main shop, May draft at the main shop, June reversed at the second branch;
        // beta: May posted at the second branch.
        UUID apr = invoice(owner, books, books.branch(), alpha, "PI/1", "SI-APR-100", "2026-04-10", "POSTED",
                "1000", "25", "25", "10", "5", "50", "1105");
        UUID may = invoice(owner, books, books.branch(), alpha, "PI/2", "SI-MAY-200", "2026-05-10", "DRAFT",
                "200", "0", "0", "0", "0", "0", "200");
        UUID jun = invoice(owner, books, books.branch2(), alpha, "PI/3", "SI-JUN-300", "2026-06-10", "REVERSED",
                "300", "0", "0", "0", "0", "0", "300");
        UUID betaMay = invoice(owner, books, books.branch2(), beta, "PI/4", "OTHER-77", "2026-05-10", "POSTED",
                "400", "10", "10", "0", "0", "0", "420");

        // Everything: drafts and reversed are listed; newest invoice date first, equal dates by id descending.
        String all = call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.totalPages").value(1)).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(25)).andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].id").value(jun.toString()))
                .andExpect(jsonPath("$.items[3].id").value(apr.toString()))
                .andReturn().getResponse().getContentAsString();
        // The two May invoices tie on date: the higher id comes first. Two ids made in the same millisecond don't
        // always sort in creation order, so the expected order is read from the ids themselves.
        boolean betaFirst = betaMay.toString().compareTo(may.toString()) > 0;
        org.assertj.core.api.Assertions.assertThat(JsonPath.<String>read(all, "$.items[1].id"))
                .isEqualTo((betaFirst ? betaMay : may).toString());
        org.assertj.core.api.Assertions.assertThat(JsonPath.<String>read(all, "$.items[2].id"))
                .isEqualTo((betaFirst ? may : betaMay).toString());

        // The whole shape of one item, money as 4-decimal text, tax = cgst + sgst + igst + cess.
        call(get(BASE).param("q", "SI-APR"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(apr.toString()))
                .andExpect(jsonPath("$.items[0].branchId").value(books.branch().toString()))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/1"))
                .andExpect(jsonPath("$.items[0].docDate").value("2026-04-10"))
                .andExpect(jsonPath("$.items[0].supplierId").value(alpha.toString()))
                .andExpect(jsonPath("$.items[0].supplierName").value("Alpha Distributors"))
                .andExpect(jsonPath("$.items[0].supplierInvoiceNo").value("SI-APR-100"))
                .andExpect(jsonPath("$.items[0].supplierInvoiceDate").value("2026-04-10"))
                .andExpect(jsonPath("$.items[0].status").value("POSTED"))
                .andExpect(jsonPath("$.items[0].taxableTotal").value("1000.0000"))
                .andExpect(jsonPath("$.items[0].taxTotal").value("65.0000"))
                .andExpect(jsonPath("$.items[0].discountTotal").value("50.0000"))
                .andExpect(jsonPath("$.items[0].grandTotal").value("1105.0000"))
                .andExpect(jsonPath("$.items[0].version").value(0));

        // Status, any case.
        call(get(BASE).param("status", "draft"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(may.toString()));
        call(get(BASE).param("status", "POSTED"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE).param("status", "Reversed"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(jun.toString()));
        // Supplier, branch.
        call(get(BASE).param("supplierId", beta.toString()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(betaMay.toString()));
        call(get(BASE).param("branchId", books.branch2().toString()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE).param("branchId", books.branch().toString()).param("supplierId", beta.toString()), owner)
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totalPages").value(0));
        // Dates (inclusive).
        call(get(BASE).param("from", "2026-05-10").param("to", "2026-05-10"), owner)
                .andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE).param("from", "2026-05-11"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE).param("to", "2026-04-30"), owner).andExpect(jsonPath("$.totalItems").value(1));
        // Search: our number, the supplier's number, the supplier's name; any case; wildcards are literal.
        call(get(BASE).param("q", "pi/3"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(jun.toString()));
        call(get(BASE).param("q", "other-77"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE).param("q", "ALPHA dist"), owner).andExpect(jsonPath("$.totalItems").value(3));
        call(get(BASE).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE).param("q", "  zz  "), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Paging.
        call(get(BASE).param("size", "3"), owner).andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.totalItems").value(4));
        call(get(BASE).param("size", "3").param("page", "1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(apr.toString()));
        call(get(BASE).param("size", "3").param("page", "9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalItems").value(4));
    }

    @Test
    void badInputIsA400WithAReadableCode() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pinvbad", "items-terms");
        call(get(BASE).param("q", "a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_SEARCH_TOO_SHORT"));
        call(get(BASE).param("status", "SHIPPED"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INVOICE_STATUS_INVALID"));
        call(get(BASE).param("from", "2026-05-02").param("to", "2026-05-01"), owner)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_INVOICE_DATE_RANGE_INVALID"));
        call(get(BASE).param("size", "0"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("size", "201"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("page", "-1"), owner).andExpect(status().isBadRequest());
        call(get(BASE).param("supplierId", "not-a-uuid"), owner).andExpect(status().isBadRequest());
        // Nothing exists: an empty page, not an error.
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void anotherTenantNeverSeesTheInvoices() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pinva", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pinvb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "SUPPLIER", "Alpha Distributors");
        invoice(a, books, books.branch(), supplier, "PI/1", "SI-1", "2026-04-10", "POSTED", "10", "0", "0", "0", "0",
                "0", "10");

        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
        // A supplier or branch id of another tenant is just a filter that matches nothing, never a 404 or a leak.
        call(get(BASE).param("supplierId", supplier.toString()), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE).param("branchId", books.branch().toString()), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE).param("q", "Alpha"), b).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void permissionMatrix() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pinvperm", "items-terms");
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        call(get(BASE), owner).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            mvc.perform(get(BASE).header("Authorization", staffBearer(owner, role))).andExpect(status().isOk());
        }
        for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(BASE).header("Authorization", staffBearer(owner, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
    }

    // ---------------------------------------------------------------- helpers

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

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    /** One invoice header (no lines: the list doesn't read them); money in text so the test reads like the bill. */
    private UUID invoice(SignedUp who, Books books, UUID branch, UUID supplier, String docNo, String supplierNo,
            String date, String status, String taxable, String cgst, String sgst, String igst, String cess,
            String discount, String grand) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, status, taxable_total, cgst_total, sgst_total,
                    igst_total, cess_total, discount_total, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric,
                    ?::numeric, ?::numeric, ?::numeric, ?, now(), now())""",
                id, who.tenantId(), branch, books.fy(), docNo, date, supplier, supplierNo, date, status, taxable,
                cgst, sgst, igst, cess, discount, grand,
                "DRAFT".equals(status) ? null : Timestamp.from(Instant.now())));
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
