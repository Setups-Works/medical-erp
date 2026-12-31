package com.setupsworks.marunthagam.modules.purchase;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
 * Supplier price list (/masters/suppliers/[id]/prices, PTY-11) on PostgreSQL 17: agreed and last rates side by side, the
 * last rate from the latest posted purchase only, set / change / remove an agreed rate with versions, validation,
 * inactive medicine, audit, permissions and another tenant's data. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierPriceIntegrationTest {

    private static final String BASE = "/api/v1/suppliers/";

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
    void listShowsAgreedAndLastRatesSideBySide() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pricelist", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID other = party(owner, "SUPPLIER", "Beta Pharma");
        UUID both = item(owner, "Amoxicillin 250", true);
        UUID agreedOnly = item(owner, "Cetirizine 10", true);
        UUID lastOnly = item(owner, "Paracetamol 500", true);
        item(owner, "Zinc 20", true);
        UUID onlyOther = item(owner, "Ibuprofen 400", true);
        invoice(owner, books, supplier, "PI/1", "2026-04-10", "POSTED", both, "10", "90.5");
        invoice(owner, books, supplier, "PI/2", "2026-05-20", "POSTED", both, "10", "95");
        invoice(owner, books, supplier, "PI/3", "2026-06-01", "REVERSED", both, "10", "1");
        invoice(owner, books, supplier, "PI/4", "2026-06-02", "DRAFT", both, "10", "2");
        invoice(owner, books, supplier, "PI/5", "2026-05-01", "POSTED", lastOnly, "5", "12.25");
        invoice(owner, books, other, "PI/6", "2026-05-02", "POSTED", onlyOther, "5", "7");

        // The price analysis page (PUR-15) with purchases on file: without filters, with them, and one medicine's history.
        call(get("/api/v1/purchase/price-analysis/items"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items.length()").value(3));
        call(get("/api/v1/purchase/price-analysis/items?from=2026-05-01&to=2026-05-31&supplierId=" + supplier), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));
        call(get("/api/v1/purchase/price-analysis/items/" + both), owner).andExpect(status().isOk());
        call(put(BASE + supplier + "/prices/" + both).contentType(MediaType.APPLICATION_JSON).content(rate("93")), owner)
                .andExpect(status().isOk());
        call(put(BASE + supplier + "/prices/" + agreedOnly).contentType(MediaType.APPLICATION_JSON).content(rate("4.5")),
                owner).andExpect(status().isOk());

        // Only medicines with an agreed rate or a posted purchase; by name; last rate = latest posted line.
        call(get(BASE + supplier + "/prices"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].agreedRate").value("93.0000"))
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[0].lastRate").value("95.0000"))
                .andExpect(jsonPath("$.items[0].lastDate").value("2026-05-20"))
                .andExpect(jsonPath("$.items[0].lastDocNo").value("PI/2"))
                .andExpect(jsonPath("$.items[1].itemName").value("Cetirizine 10"))
                .andExpect(jsonPath("$.items[1].agreedRate").value("4.5000"))
                .andExpect(jsonPath("$.items[1].lastRate").doesNotExist())
                .andExpect(jsonPath("$.items[2].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.items[2].agreedRate").doesNotExist())
                .andExpect(jsonPath("$.items[2].lastRate").value("12.2500"));
        call(get(BASE + supplier + "/prices?q=cetir"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + supplier + "/prices?q=c"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PURCHASE_SEARCH_TOO_SHORT"));
        call(get(BASE + supplier + "/prices?size=2&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + other + "/prices"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + UUID.randomUUID() + "/prices"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        // neither is never listed
        call(get(BASE + supplier + "/prices?q=zinc"), owner).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void setChangeAndRemoveAnAgreedRate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pricewrite", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID item = item(owner, "Amoxicillin 250", true);
        UUID inactive = item(owner, "Old Syrup", false);
        String url = BASE + supplier + "/prices/" + item;

        call(put(url).contentType(MediaType.APPLICATION_JSON).content(rate("93.5")), owner).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.agreedRate").value("93.5000"));
        // A rate exists now: changing it needs If-Match.
        call(put(url).contentType(MediaType.APPLICATION_JSON).content(rate("94")), owner)
                .andExpect(status().isPreconditionRequired());
        call(put(url).header("If-Match", "\"7\"").contentType(MediaType.APPLICATION_JSON).content(rate("94")), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(url).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(rate("94")), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.agreedRate").value("94.0000"));
        // The same rate again changes nothing.
        call(put(url).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content(rate("94.00")), owner)
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));

        for (String bad : new String[] { "0", "0.0000", "-1", "1.23456", "abc", "", "12345678901", "1,5" }) {
            call(put(url).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content(rate(bad)), owner)
                    .andExpect(status().isBadRequest());
        }
        call(put(url).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content("{}"), owner)
                .andExpect(status().isBadRequest());
        call(put(BASE + supplier + "/prices/" + inactive).contentType(MediaType.APPLICATION_JSON).content(rate("5")), owner)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PURCHASE_ITEM_INACTIVE"));
        call(put(BASE + supplier + "/prices/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content(rate("5")), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_ITEM_NOT_FOUND"));

        // Both writes were audited.
        Integer audited = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'SUPPLIER_PRICE'", Integer.class));
        org.assertj.core.api.Assertions.assertThat(audited).isEqualTo(2);

        call(delete(url), owner).andExpect(status().isPreconditionRequired());
        call(delete(url).header("If-Match", "\"0\""), owner).andExpect(status().isConflict());
        call(delete(url).header("If-Match", "\"1\""), owner).andExpect(status().isNoContent());
        call(delete(url).header("If-Match", "\"1\""), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_PRICE_NOT_FOUND"));
        call(get(BASE + supplier + "/prices"), owner).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void priceAnalysisCrossTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "priceana", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "priceanb", "items-terms");

        call(get("/api/v1/purchase/price-analysis/items"), a)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/purchase/price-analysis/items"), b)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));

        UUID foreignItem = Uuids.v7();
        call(get("/api/v1/purchase/price-analysis/items/" + foreignItem), b)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PURCHASE_PRICE_ITEM_NOT_FOUND"));
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pricea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "priceb", "items-terms");
        UUID supplier = party(a, "SUPPLIER", "Tenant A Supplier");
        UUID customer = party(a, "CUSTOMER", "Synthetic Customer");
        UUID item = item(a, "Paracetamol 500", true);
        UUID supplierB = party(b, "SUPPLIER", "Tenant B Supplier");
        call(put(BASE + supplier + "/prices/" + item).contentType(MediaType.APPLICATION_JSON).content(rate("10")), a)
                .andExpect(status().isOk());

        // Cross-tenant: B sees the same 404 as for an unknown supplier, and can't price A's medicine for its own supplier.
        call(get(BASE + supplier + "/prices"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(put(BASE + supplier + "/prices/" + item).contentType(MediaType.APPLICATION_JSON).content(rate("1")), b)
                .andExpect(status().isNotFound());
        call(delete(BASE + supplier + "/prices/" + item).header("If-Match", "\"0\""), b).andExpect(status().isNotFound());
        call(put(BASE + supplierB + "/prices/" + item).contentType(MediaType.APPLICATION_JSON).content(rate("1")), b)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PURCHASE_ITEM_NOT_FOUND"));
        call(get(BASE + customer + "/prices"), a).andExpect(status().isNotFound());

        mvc.perform(get(BASE + supplier + "/prices").header("Authorization", staffBearer(a, "INVENTORY_MANAGER")))
                .andExpect(status().isOk());
        mvc.perform(put(BASE + supplier + "/prices/" + item).header("If-Match", "\"0\"")
                .header("Authorization", staffBearer(a, "INVENTORY_MANAGER")).contentType(MediaType.APPLICATION_JSON)
                .content(rate("11"))).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "ACCOUNTANT", "BILLING_OPERATOR", "PHARMACIST" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(BASE + supplier + "/prices").header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(put(BASE + supplier + "/prices/" + item).header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON).content(rate("12"))).andExpect(status().isForbidden());
        }
        mvc.perform(get(BASE + supplier + "/prices")).andExpect(status().isUnauthorized());
    }

    private static String rate(String r) {
        return "{\"agreedRate\":\"%s\"}".formatted(r);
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

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), name, active));
        return id;
    }

    /** One invoice with one line at the given rate; the totals are just qty x rate. */
    private void invoice(SignedUp who, Books books, UUID supplier, String docNo, String date, String status, UUID item,
            String qty, String rate) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                        supplier_invoice_no, supplier_invoice_date, status, taxable_total, grand_total, posted_at,
                        created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric * ?::numeric, ?::numeric * ?::numeric,
                        ?, now(), now())""",
                    id, who.tenantId(), books.branch(), books.fy(), docNo, date, supplier, "S-" + docNo, date, status,
                    qty, rate, qty, rate, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()));
            jdbc.update("""
                    insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, qty, rate, taxable,
                        gst_rate, line_total, created_at, updated_at)
                    values (?, ?, ?, 1, ?, ?::numeric, ?::numeric, ?::numeric * ?::numeric, 5, ?::numeric * ?::numeric,
                        now(), now())""",
                    Uuids.v7(), who.tenantId(), id, item, qty, rate, qty, rate, qty, rate);
            return null;
        });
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
