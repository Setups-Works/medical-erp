package com.setupsworks.marunthagam.modules.payment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.payment.SupplierPaymentSupport.Books;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The two configuration choices of supplier payments: which payment modes are cheques
 * ({@code meno.payment.cheque-mode-codes}) and whether a RECORDED post-dated cheque counts before it clears
 * ({@code meno.payment.count-pdc-before-clearance}). Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.payment.cheque-mode-codes=CHQ",
        "meno.payment.count-pdc-before-clearance=false"
})
@AutoConfigureMockMvc
class SupplierPaymentConfigIntegrationTest {

    private static final String BASE = "/api/v1/supplier-payments";
    private static final String TODAY = SupplierPaymentSupport.TODAY.toString();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    private ResultActions record(SignedUp who, String json) throws Exception {
        return mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "k-" + UUID.randomUUID()).header("Authorization", who.bearer()).content(json));
    }

    private static String json(UUID supplier, UUID branch, String mode, String amount, String extra) {
        return "{\"supplierId\":\"%s\",\"branchId\":\"%s\",\"paymentDate\":\"%s\",\"amount\":\"%s\",\"modeCode\":\"%s\"%s}"
                .formatted(supplier, branch, TODAY, amount, mode, extra);
    }

    @Test
    void chequeModesNeedChequeDetailsAndOthersMustNotCarryThem() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paycfgchq", "items-terms");
        SupplierPaymentSupport fx = new SupplierPaymentSupport(jdbc);
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Config Supplier");
        fx.mode(owner, "CHQ", "Cheque", true);
        fx.mode(owner, "BANK", "Bank transfer", true);
        String cheque = ",\"chequeNo\":\"123456\",\"chequeDate\":\"" + TODAY + "\",\"chequeBank\":\"Test Bank\"";

        mvc.perform(get(BASE + "/options").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.chequeModesConfigured").value(true))
                .andExpect(jsonPath("$.modes[?(@.code=='CHQ')].cheque").value(true))
                .andExpect(jsonPath("$.modes[?(@.code=='BANK')].cheque").value(false));
        record(owner, json(supplier, books.branch(), "CHQ", "10", "")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_CHEQUE_INVALID"));
        record(owner, json(supplier, books.branch(), "BANK", "10", cheque)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_CHEQUE_INVALID"));
        record(owner, json(supplier, books.branch(), "CHQ", "10", cheque)).andExpect(status().isCreated());
        record(owner, json(supplier, books.branch(), "BANK", "10", "")).andExpect(status().isCreated());
    }

    @Test
    void aPostDatedChequeCountsOnlyOnceClearedWhenTheFlagIsOff() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "paycfgpdc", "items-terms");
        SupplierPaymentSupport fx = new SupplierPaymentSupport(jdbc);
        Books books = fx.books(owner, true);
        UUID supplier = fx.party(owner, "SUPPLIER", "Pdc Supplier");
        fx.mode(owner, "CHQ", "Cheque", true);
        UUID bill = fx.invoice(owner, books, books.branch(), supplier, "PI/1", SupplierPaymentSupport.TODAY.minusDays(5).toString(), "POSTED", "1000");
        String future = LocalDate.parse(TODAY).plusDays(20).toString();
        String cheque = ",\"chequeNo\":\"123456\",\"chequeDate\":\"" + future + "\",\"chequeBank\":\"Test Bank\","
                + "\"allocations\":[{\"invoiceId\":\"" + bill + "\",\"amount\":\"400\"}]";

        String created = record(owner, json(supplier, books.branch(), "CHQ", "400", cheque)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(created, "$.id"));
        // Pending: the supplier pages do not count it yet ...
        mvc.perform(get("/api/v1/suppliers/" + supplier + "/outstanding").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.bills[0].openAmount").value("1000.0000"))
                .andExpect(jsonPath("$.totals.payments").value("0.0000"));
        // ... but the bill's open amount still counts it for allocation, so it cannot be paid twice.
        record(owner, json(supplier, books.branch(), "CHQ", "700", cheque.replace("400", "700")))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PAYMENT_ALLOCATION_EXCEEDS_OPEN"));
        // Cleared: it counts.
        mvc.perform(post(BASE + "/" + id + "/clear").header("If-Match", "\"0\"").header("Authorization", owner.bearer()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/suppliers/" + supplier + "/outstanding").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.bills[0].openAmount").value("600.0000"))
                .andExpect(jsonPath("$.totals.payments").value("400.0000"));
    }
}
