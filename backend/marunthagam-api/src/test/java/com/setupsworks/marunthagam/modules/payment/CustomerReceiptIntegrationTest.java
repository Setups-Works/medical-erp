package com.setupsworks.marunthagam.modules.payment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

/** Customer receipts (ACC-01) on PostgreSQL 17: what they do to what is owed, and who may see them. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerReceiptIntegrationTest {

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
    void aReceiptComesOffTheInvoiceItNamesAndReversingPutsItBack() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rcpta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "rcptb", "items-terms");
        var support = new SupplierPaymentSupport(jdbc);
        var books = support.books(a, false);
        series(a, books.branch(), books.fy());
        support.mode(a, "CASH", "Cash", true);
        UUID customer = support.party(a, "CUSTOMER", "Ravi Stores");
        UUID onCredit = invoice(a, books, customer, "INV-1", "CREDIT", "500.00");
        invoice(a, books, customer, "INV-2", "CASH", "80.00");
        String outstanding = "/api/v1/customers/" + customer + "/outstanding";

        // The cash bill was paid when it was made: only the credit bill is owed.
        read(a, outstanding).andExpect(jsonPath("$.totals.outstanding").value("500.0000"))
                .andExpect(jsonPath("$.invoices.length()").value(1));

        String body = """
                {"customerId":"%s","branchId":"%s","receiptDate":"%s","amount":"200","modeCode":"CASH",
                 "allocations":[{"invoiceId":"%s","amount":"200"}]}""".formatted(customer, books.branch(),
                SupplierPaymentSupport.TODAY, onCredit);
        String made = send(a.bearer(), "rcpt-key-0001", body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.docNo").value(org.hamcrest.Matchers.endsWith("000001")))
                .andExpect(jsonPath("$.allocations[0].docNo").value("INV-1"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        send(a.bearer(), "rcpt-key-0001", body).andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true")).andExpect(jsonPath("$.id").value(id));
        read(a, outstanding).andExpect(jsonPath("$.totals.outstanding").value("300.0000"))
                .andExpect(jsonPath("$.invoices[0].openAmount").value("300.0000"));
        send(a.bearer(), "rcpt-key-0002", body.replace("\"200\"", "\"301\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECEIPT_ALLOCATION_EXCEEDS_OPEN"));
        read(a, "/api/v1/dashboard/finance").andExpect(jsonPath("$.tiles[9].key").value("RECEIVABLES"))
                .andExpect(jsonPath("$.tiles[9].value").value("300.00"));

        read(a, "/api/v1/credit/customers").andExpect(jsonPath("$.items[?(@.id == '" + customer + "')].outstanding")
                .value(org.hamcrest.Matchers.contains("300.0000")));

        // Another business sees none of it and can't post against this customer.
        read(b, URL).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(URL + "/" + id).header("Authorization", b.bearer())).andExpect(status().isNotFound());
        send(b.bearer(), "rcpt-key-0003", body).andExpect(status().isNotFound());
        mvc.perform(get(URL).header("Authorization", SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a,
                "BRANCH_MANAGER"))).andExpect(status().isForbidden());

        mvc.perform(post(URL + "/" + id + "/reverse").header("Authorization", a.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Entered twice\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
        read(a, outstanding).andExpect(jsonPath("$.totals.outstanding").value("500.0000"));
    }

    private ResultActions read(SignedUp who, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", who.bearer())).andExpect(status().isOk());
    }

    private ResultActions send(String bearer, String key, String body) throws Exception {
        return mvc.perform(post(URL).header("Authorization", bearer).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void series(SignedUp who, UUID branch, UUID fy) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at,
                                           updated_at)
                values (?, ?, ?, 'RCT', ?, 'RCT', 6, now(), now())""", Uuids.v7(), who.tenantId(), branch, fy));
    }

    private UUID invoice(SignedUp who, SupplierPaymentSupport.Books books, UUID customer, String docNo, String mode,
            String total) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    party_id, customer_name, payment_mode_label, status, grand_total, posted_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'RETAIL', ?, 'Ravi Stores', ?, 'POSTED', ?::numeric, ?, ?, ?)""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo,
                Date.valueOf(SupplierPaymentSupport.TODAY), customer, mode, total, now, now, now));
        return id;
    }
}
