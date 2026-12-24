package com.setupsworks.marunthagam.modules.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * MOB-03 field collection: a sales representative records a receipt only for their own salesman's customers, sees only
 * their own receipts, and can't clear or reverse; another business sees none of it. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms", "meno.security.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class FieldCollectionIntegrationTest {

    private static final String URL = "/api/v1/customer-receipts";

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

    @Test
    void aRepresentativeCollectsFromTheirOwnCustomersOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "colla", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "collb", "items-terms");
        var support = new SupplierPaymentSupport(jdbc);
        var books = support.books(a, false);
        series(a, books.branch(), books.fy());
        support.mode(a, "CASH", "Cash", true);
        UUID mine = support.party(a, "CUSTOMER", "Own Shop");
        UUID theirs = support.party(a, "CUSTOMER", "Other Shop");
        UUID invoice = invoice(a, books, mine, "INV-1", "500.00");

        String rep = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a, "SALES_REP");
        UUID salesman = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            UUID repId = jdbc.queryForObject("select id from app_user where tenant_id = ? and id <> ?", UUID.class,
                    a.tenantId(), a.userId());
            jdbc.update("insert into salesman (id, tenant_id, code, name, created_at, updated_at) values (?, ?, 'S1', 'Test Salesman', now(), now())", salesman, a.tenantId());
            jdbc.update("insert into customer_sales_setup (tenant_id, party_id, salesman_id, created_at, updated_at) values (?, ?, ?, now(), now())", a.tenantId(), mine, salesman);
            jdbc.update("insert into salesman_login (tenant_id, salesman_id, user_id, created_at, updated_at) values (?, ?, ?, now(), now())", a.tenantId(), salesman, repId);
            jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())", repId, a.tenantId(), books.branch());
            return null;
        });

        read(rep, URL + "/options").andExpect(jsonPath("$.businessName").value("Test Medicals"))
                .andExpect(jsonPath("$.branches.length()").value(1));
        read(rep, URL + "/collect/customers").andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Own Shop"));
        read(rep, URL + "/collect/customers/" + mine + "/invoices?branchId=" + books.branch())
                .andExpect(jsonPath("$[0].docNo").value("INV-1")).andExpect(jsonPath("$[0].open").value("500.0000"));
        mvc.perform(get(URL + "/collect/customers/" + theirs + "/invoices?branchId=" + books.branch())
                .header("Authorization", rep)).andExpect(status().isNotFound());

        // The office records one; the representative must not see it.
        String office = JsonPath.read(send(a.bearer(), "office-key-01", body(mine, books.branch(), "50", null, SupplierPaymentSupport.TODAY.toString()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        String body = body(mine, books.branch(), "200", invoice, SupplierPaymentSupport.TODAY.toString());
        String id = JsonPath.read(send(rep, "field-key-001", body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(rep, "field-key-001", body).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        send(rep, "field-key-002", body(theirs, books.branch(), "10", null, SupplierPaymentSupport.TODAY.toString()))
                .andExpect(status().isNotFound());
        send(rep, "field-key-003", body(mine, books.branch(), "10", null, SupplierPaymentSupport.TODAY.minusDays(30).toString()))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("RECEIPT_DATE_INVALID"));

        read(rep, URL).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(id));
        read(rep, URL + "/" + id).andExpect(jsonPath("$.allocations[0].docNo").value("INV-1"));
        mvc.perform(get(URL + "/" + office).header("Authorization", rep)).andExpect(status().isNotFound());
        mvc.perform(post(URL + "/" + id + "/reverse").header("Authorization", rep).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Mine\"}")).andExpect(status().isForbidden());

        // A representative nobody linked to a salesman collects from nobody.
        String unlinked = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a, "SALES_REP");
        read(unlinked, URL + "/collect/customers").andExpect(jsonPath("$.length()").value(0));
        send(unlinked, "field-key-004", body).andExpect(status().isNotFound());

        // Another business.
        read(b.bearer(), URL + "/collect/customers").andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(URL + "/collect/customers/" + mine + "/invoices?branchId=" + books.branch())
                .header("Authorization", b.bearer())).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/" + id).header("Authorization", b.bearer())).andExpect(status().isNotFound());
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.queryForObject("select count(*) from customer_receipt", Integer.class))).isZero();

        String pharmacist = SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a, "PHARMACIST");
        mvc.perform(get(URL + "/collect/customers").header("Authorization", pharmacist)).andExpect(status().isForbidden());
    }

    private static String body(UUID customer, UUID branch, String amount, UUID invoice, String date) {
        String allocations = invoice == null ? "[]" : "[{\"invoiceId\":\"%s\",\"amount\":\"%s\"}]".formatted(invoice, amount);
        return "{\"customerId\":\"%s\",\"branchId\":\"%s\",\"receiptDate\":\"%s\",\"amount\":\"%s\",\"modeCode\":\"CASH\",\"allocations\":%s}"
                .formatted(customer, branch, date, amount, allocations);
    }

    private ResultActions read(String bearer, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer)).andExpect(status().isOk());
    }

    private ResultActions send(String bearer, String key, String body) throws Exception {
        return mvc.perform(post(URL).header("Authorization", bearer).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void series(SignedUp who, UUID branch, UUID fy) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at)
                values (?, ?, ?, 'RCT', ?, 'RCT', 6, now(), now())""", Uuids.v7(), who.tenantId(), branch, fy));
    }

    private UUID invoice(SignedUp who, SupplierPaymentSupport.Books books, UUID customer, String docNo, String total) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    party_id, customer_name, payment_mode_label, status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'RETAIL', ?, 'Own Shop', 'CREDIT', 'POSTED', ?::numeric, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo,
                Date.valueOf(SupplierPaymentSupport.TODAY), customer, total, now, now, now));
        return id;
    }
}
