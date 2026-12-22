package com.setupsworks.meno.modules.payment;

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
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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

/** Cheque bounce (ACC-14) on PostgreSQL 17: the receipt is reversed, the invoices open again, the bounce is recorded once, and no other business sees it. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ChequeBounceIntegrationTest {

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
    void aBouncedChequeReversesItsReceiptReopensTheInvoiceAndIsRecordedOnce() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bnca", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bncb", "items-terms");
        var support = new SupplierPaymentSupport(jdbc);
        var books = support.books(a, false);
        series(a, books.branch(), books.fy());
        support.mode(a, "CASH", "Cash", true);
        UUID customer = support.party(a, "CUSTOMER", "Ravi Stores");
        UUID onCredit = invoice(a, books, customer, "INV-1", "CREDIT", "500.00");
        String outstanding = "/api/v1/customers/" + customer + "/outstanding";
        String today = SupplierPaymentSupport.TODAY.toString();

        String cheque = """
                {"customerId":"%s","branchId":"%s","receiptDate":"%s","amount":"200","modeCode":"CASH",
                 "chequeNo":"004512","chequeDate":"%s","chequeBank":"Sample Bank",
                 "allocations":[{"invoiceId":"%s","amount":"200"}]}""".formatted(customer, books.branch(), today, today, onCredit);
        String made = send(a.bearer(), "bnc-key-0001", cheque).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.id");
        read(a, outstanding).andExpect(jsonPath("$.totals.outstanding").value("300.0000"));

        read(a, "/api/v1/cheque-bounces/options").andExpect(jsonPath("$.reasons.length()").value(6)).andExpect(jsonPath("$.chargeEnabled").value(false))
                .andExpect(jsonPath("$.flagAfter").value(1));
        mvc.perform(get(URL + "/" + id + "/bounce").header("Authorization", a.bearer())).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BOUNCE_NOT_FOUND"));

        // Refusals first: a wrong reason, a future day, a charge while the setting is off, no version.
        bounce(a, id, "\"0\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"NOPE\"}").andExpect(status().isBadRequest());
        bounce(a, id, "\"0\"", "{\"bouncedOn\":\"" + java.time.LocalDate.parse(today).plusDays(3) + "\",\"reasonCode\":\"INSUFFICIENT_FUNDS\"}").andExpect(status().isBadRequest());
        bounce(a, id, "\"0\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"INSUFFICIENT_FUNDS\",\"charge\":\"250.00\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("BOUNCE_CHARGE_OFF"));
        mvc.perform(post(URL + "/" + id + "/bounce").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"INSUFFICIENT_FUNDS\"}")).andExpect(status().isPreconditionRequired());

        // Another business can't bounce it or see it.
        bounce(b, id, "\"0\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"INSUFFICIENT_FUNDS\"}").andExpect(status().isNotFound());
        mvc.perform(get(URL + "/" + id + "/bounce").header("Authorization", b.bearer())).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));
        read(b, "/api/v1/cheque-bounces").andExpect(jsonPath("$.items").isEmpty());

        // The bounce: receipt reversed, the invoice open again, history shows it and the customer is flagged.
        bounce(a, id, "\"0\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"INSUFFICIENT_FUNDS\",\"note\":\"Returned by bank\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.reasonLabel").value("Funds insufficient")).andExpect(jsonPath("$.chequeNo").value("004512"))
                .andExpect(jsonPath("$.amount").value("200.00")).andExpect(jsonPath("$.chargeBilled").value(false));
        read(a, URL + "/" + id).andExpect(jsonPath("$.status").value("REVERSED")).andExpect(jsonPath("$.reversalReason").value("Cheque bounced: Funds insufficient"));
        read(a, outstanding).andExpect(jsonPath("$.totals.outstanding").value("500.0000"));
        read(a, URL + "/" + id + "/bounce").andExpect(jsonPath("$.note").value("Returned by bank"));
        read(a, "/api/v1/cheque-bounces?customerId=" + customer).andExpect(jsonPath("$.count").value(1)).andExpect(jsonPath("$.flagged").value(true))
                .andExpect(jsonPath("$.items.length()").value(1));
        // Only once.
        bounce(a, id, "\"1\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"OTHER\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOUNCE_ALREADY_RECORDED"));

        // A receipt that is not a cheque cannot bounce.
        String cash = """
                {"customerId":"%s","branchId":"%s","receiptDate":"%s","amount":"50","modeCode":"CASH"}""".formatted(customer, books.branch(), today);
        String cashId = JsonPath.read(send(a.bearer(), "bnc-key-0002", cash).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        bounce(a, cashId, "\"0\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"OTHER\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BOUNCE_NOT_A_CHEQUE"));
        // Without the receipt permission the page is closed.
        mvc.perform(get("/api/v1/cheque-bounces").header("Authorization", SupplierPaymentSupport.bearerFor(mvc, users, passwordEncoder, a, "BRANCH_MANAGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void withTheSettingOnTheBankChargeIsBilledToTheCustomerAsOneVoucherAndTheManagersAreTold() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bnch", "items-terms");
        var support = new SupplierPaymentSupport(jdbc);
        var books = support.books(a, false);
        series(a, books.branch(), books.fy());
        support.mode(a, "CASH", "Cash", true);
        UUID customer = support.party(a, "CUSTOMER", "Ravi Stores");
        UUID onCredit = invoice(a, books, customer, "INV-9", "CREDIT", "500.00");
        String today = SupplierPaymentSupport.TODAY.toString();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'payment.bounce_charge_enabled', 'true', now())", a.tenantId()));

        String cheque = """
                {"customerId":"%s","branchId":"%s","receiptDate":"%s","amount":"200","modeCode":"CASH",
                 "chequeNo":"004599","chequeDate":"%s","chequeBank":"Sample Bank",
                 "allocations":[{"invoiceId":"%s","amount":"200"}]}""".formatted(customer, books.branch(), today, today, onCredit);
        String id = JsonPath.read(send(a.bearer(), "bnc-key-0010", cheque).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        read(a, "/api/v1/cheque-bounces/options").andExpect(jsonPath("$.chargeEnabled").value(true));
        bounce(a, id, "\"0\"", "{\"bouncedOn\":\"" + today + "\",\"reasonCode\":\"INSUFFICIENT_FUNDS\",\"charge\":\"250.00\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.chargeBilled").value(true)).andExpect(jsonPath("$.charge").value("250.00"));

        int vouchers = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from voucher where tenant_id = ? and source_type = 'CHEQUE_BOUNCE' and voucher_type = 'BOUNCE_CHARGE' and total = 250", Integer.class, a.tenantId()));
        org.assertj.core.api.Assertions.assertThat(vouchers).isEqualTo(1);
        int notices = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from notification where tenant_id = ? and kind = 'CHEQUE_BOUNCED'", Integer.class, a.tenantId()));
        org.assertj.core.api.Assertions.assertThat(notices).isGreaterThanOrEqualTo(1);
    }

    private ResultActions bounce(SignedUp who, String id, String version, String json) throws Exception {
        return mvc.perform(post(URL + "/" + id + "/bounce").header("Authorization", who.bearer()).header("If-Match", version)
                .contentType(MediaType.APPLICATION_JSON).content(json));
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
