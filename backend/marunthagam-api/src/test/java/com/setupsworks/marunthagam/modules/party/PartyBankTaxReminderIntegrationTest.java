package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup;
import com.setupsworks.marunthagam.modules.reporting.service.PaymentReminderRunner;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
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
 * The supplier page's last four features on PostgreSQL 17: bank changes that a second person approves (PTY-20), payment
 * reminders (PTY-21), income-tax fields (PTY-22) and MSME details with the payables report (PTY-23). Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.payment.vault.wrapping-keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "meno.payment.vault.key-id=k1"
})
@AutoConfigureMockMvc
class PartyBankTaxReminderIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    private static final String REMINDERS = "/api/v1/parties/{id}/reminders";
    private static final String CONSENT = "/api/v1/parties/{id}/whatsapp-consent";
    private static final String NUMBER = "123456789012";

    @BeforeEach
    void directory() {
        when(reference.ifsc(anyString())).thenReturn(Optional.empty());
        when(reference.ifsc("HDFC0001234")).thenReturn(Optional.of(new ReferenceLookup.Ifsc("HDFC0001234",
                "HDFC Bank", "Anna Nagar", "1 Test Road", "Chennai", "Chennai", "Tamil Nadu")));
    }

    @Test
    void aBankChangeWaitsForASecondPersonWhenApprovalIsOn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bankappr", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "bankappr2", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors", null);
        String url = "/api/v1/suppliers/" + supplier + "/bank-account";
        setting(owner, "party.bank_approval_enabled", "true");

        String res = call(put(url), owner.bearer(), bank(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.account").doesNotExist()).andExpect(jsonPath("$.approvalRequired").value(true))
                .andExpect(jsonPath("$.pending.accountLast4").value("9012")).andExpect(jsonPath("$.pending.mine").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(res).doesNotContain(NUMBER);
        String change = JsonPath.read(res, "$.pending.id");
        String act = url + "/changes/" + change;

        call(put(url), owner.bearer(), bank(), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_CHANGE_PENDING"));
        // The person who asked can't approve, and an accountant isn't an approver.
        call(post(act + "/approve"), owner.bearer(), null, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_SELF_APPROVAL"));
        call(post(act + "/approve"), staff(owner, "ACCOUNTANT"), null, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(post(act + "/approve"), stranger.bearer(), null, null).andExpect(status().isNotFound());

        call(post(act + "/approve"), staff(owner, "OWNER"), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountLast4").value("9012")).andExpect(jsonPath("$.pending").doesNotExist());
        call(post(act + "/approve"), staff(owner, "OWNER"), null, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_CHANGE_CLOSED"));

        // A replacement is asked for, rejected, asked again and withdrawn by its maker.
        call(put(url), owner.bearer(), bank(), "\"0\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountLast4").value("9012")).andExpect(jsonPath("$.pending.id").exists());
        String second = JsonPath.read(call(get(url), owner.bearer(), null, null).andReturn().getResponse().getContentAsString(), "$.pending.id");
        call(post(url + "/changes/" + second + "/reject"), staff(owner, "OWNER"), "{\"note\":\"Not our bank\"}", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.pending").doesNotExist())
                .andExpect(jsonPath("$.account.accountLast4").value("9012"));
        call(put(url), owner.bearer(), bank(), "\"0\"").andExpect(status().isOk());
        String third = JsonPath.read(call(get(url), owner.bearer(), null, null).andReturn().getResponse().getContentAsString(), "$.pending.id");
        call(post(url + "/changes/" + third + "/withdraw"), staff(owner, "OWNER"), null, null).andExpect(status().isForbidden());
        call(post(url + "/changes/" + third + "/withdraw"), owner.bearer(), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").doesNotExist());

        String audit = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForList(
                "select * from audit_log where tenant_id = ?", owner.tenantId()).toString());
        assertThat(audit).contains("waiting for approval", "Approved the bank account").doesNotContain(NUMBER);
    }

    @Test
    void incomeTaxAndMsmeDetailsAreValidatedAndGuardedByTheVersion() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "taxmsme", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "taxmsme2", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Beta Pharma", "33ABCDE1234F1Z5");
        UUID customer = party(owner, "CUSTOMER", "Gamma Clinic", null);
        String url = "/api/v1/parties/" + supplier + "/tax";

        call(get(url), owner.bearer(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.tdsApplicable").value(false))
                .andExpect(jsonPath("$.msmeMaxDays").value(45)).andExpect(jsonPath("$.tdsSections.length()").value(6));
        call(get(url), stranger.bearer(), null, null).andExpect(status().isNotFound());
        call(put(url), stranger.bearer(), tax("ABCDE1234F", false, null, null, null, null), "\"0\"").andExpect(status().isNotFound());

        call(put(url), owner.bearer(), tax("ABCDE123", false, null, null, null, null), "\"0\"").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_PAN_INVALID"));
        call(put(url), owner.bearer(), tax("AAAAA1111A", false, null, null, null, null), "\"0\"").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_PAN_GSTIN_MISMATCH"));
        call(put(url), owner.bearer(), tax("ABCDE1234F", true, null, null, null, null), "\"0\"").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_TDS_SECTION_REQUIRED"));
        call(put(url), owner.bearer(), tax(null, false, null, "NOT_APPLICABLE", "UDYAM-TN-00-0000001", null), "\"0\"")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_UDYAM_INVALID"));
        call(put(url), owner.bearer(), tax(null, false, null, "MEDIUM", null, 30), "\"0\"").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_MSME_AGREEMENT_INVALID"));
        call(put(url), owner.bearer(), tax(null, false, null, "SMALL", null, 46), "\"0\"").andExpect(status().isBadRequest());

        call(put(url), owner.bearer(), tax("ABCDE1234F", true, "194Q", "SMALL", "UDYAM-TN-00-0000001", 30), "\"0\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.pan").value("ABCDE1234F"))
                .andExpect(jsonPath("$.tdsSection").value("194Q")).andExpect(jsonPath("$.msmeCategory").value("SMALL"))
                .andExpect(jsonPath("$.msmeAgreementDays").value(30)).andExpect(jsonPath("$.version").value(1));
        call(put(url), owner.bearer(), tax("ABCDE1234F", false, null, null, null, null), "\"0\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(url), staff(owner, "BILLING_OPERATOR"), tax("ABCDE1234F", false, null, null, null, null), "\"1\"")
                .andExpect(status().isForbidden());

        // MSME details are a supplier's.
        call(put("/api/v1/parties/" + customer + "/tax"), owner.bearer(), tax(null, false, null, "MICRO", null, null), "\"0\"")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_MSME_SUPPLIER_ONLY"));

        String audit = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForList(
                "select * from audit_log where tenant_id = ?", owner.tenantId()).toString());
        assertThat(audit).contains("income-tax and MSME");
        // The database refuses a section without tax being deducted, even past the service.
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                        () -> jdbc.update("update party set tds_applicable = false where id = ?", supplier)));
    }

    @Test
    void remindersAreConfiguredSentOnceAndTheMsmeReportShowsWhatIsLate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "remind", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "remind2", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Delta Labs", null);
        UUID customer = party(owner, "CUSTOMER", "Epsilon Chemist", null);
        jdbc("update party set phone = '9876543210' where id = ?", owner, customer);
        String url = REMINDERS.replace("{id}", supplier.toString());

        call(put(url), owner.bearer(), reminder("[7,3,0]", true, false), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_REMINDERS_OFF"));
        setting(owner, "party.payment_reminders_enabled", "true");
        call(get(url), stranger.bearer(), null, null).andExpect(status().isNotFound());
        call(put(url), owner.bearer(), reminder("[]", true, false), null).andExpect(status().isBadRequest());
        call(put(url), owner.bearer(), reminder("[61]", true, false), null).andExpect(status().isBadRequest());
        call(put(url), owner.bearer(), reminder("[3]", false, false), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_REMINDER_CHANNEL_REQUIRED"));
        call(put(url), owner.bearer(), reminder("[3]", true, true), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PARTY_REMINDER_SMS_CUSTOMER_ONLY"));
        call(put(url), staff(owner, "BILLING_OPERATOR"), reminder("[3]", true, false), null).andExpect(status().isForbidden());
        call(put(url), owner.bearer(), reminder("[7,3,0]", true, false), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.daysBefore[0]").value(0)).andExpect(jsonPath("$.version").value(0));
        call(put(url), owner.bearer(), reminder("[5]", true, false), null).andExpect(status().isConflict());

        String customerUrl = REMINDERS.replace("{id}", customer.toString());
        when(sms.enabled()).thenReturn(true);
        when(sms.ready("PAYMENT_REMINDER")).thenReturn(true);
        call(put(customerUrl), owner.bearer(), reminder("[2]", true, true), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.viaSms").value(true));

        // A supplier bill due in 5 days (rule day 7, caught up) and a customer invoice due in 2 days.
        openBill(owner, supplier, "S-1", TODAY.minusDays(10), TODAY.plusDays(5), "CR");
        openBill(owner, customer, "C-1", TODAY.minusDays(10), TODAY.plusDays(2), "DR");
        int first = TenantContext.callAs(owner.tenantId(), owner.userId(), runner::run);
        int second = TenantContext.callAs(owner.tenantId(), owner.userId(), runner::run);
        assertThat(first).isEqualTo(2);
        assertThat(second).as("a second run sends nothing").isZero();
        assertThat(count(owner, "select count(*) from notification where kind = 'PAYMENT_DUE'")).isEqualTo(2);
        verify(sms, times(1)).send(any(SmsSender.OutgoingSms.class));

        // With the pharmacy's own registered template the reminder is that text, under its own DLT ids, and is logged.
        jdbc("insert into sms_setting (id, tenant_id, enabled, sender_id, entity_id, created_at, updated_at) values (?, '" + owner.tenantId()
                + "', true, 'TESTHQ', '1234567890123', now(), now())", owner, UUID.randomUUID());
        jdbc("insert into sms_template (id, tenant_id, purpose, name, dlt_template_id, category, body, created_at, updated_at) values (?, '" + owner.tenantId()
                + "', 'PAYMENT_REMINDER', 'Reminder', '1107000000000001', 'SERVICE_IMPLICIT', 'Bill {#var#} of Rs {#var#} is due on {#var#}.', now(), now())", owner, UUID.randomUUID());
        openBill(owner, customer, "C-2", TODAY.minusDays(10), TODAY.plusDays(2), "DR");
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), runner::run)).isEqualTo(1);
        var texts = org.mockito.ArgumentCaptor.forClass(SmsSender.OutgoingSms.class);
        verify(sms, times(2)).send(texts.capture());
        assertThat(texts.getValue().templateId()).isEqualTo("1107000000000001");
        assertThat(texts.getValue().text()).startsWith("Bill C-2 of Rs ").contains(" is due on ");
        assertThat(count(owner, "select count(*) from sms_log where purpose = 'PAYMENT_REMINDER' and status = 'SENT'")).isEqualTo(1);

        call(delete(url), owner.bearer(), null, "\"0\"").andExpect(status().isNoContent());
        call(get(url), owner.bearer(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(false));

        // MSME: a small supplier with the 15-day default, a bill 20 days old is 5 days late.
        UUID small = party(owner, "SUPPLIER", "Zeta Works", null);
        jdbc("update party set msme_category = 'SMALL', udyam_no = 'UDYAM-TN-00-0000002' where id = ?", owner, small);
        openBill(owner, small, "Z-1", TODAY.minusDays(20), TODAY.minusDays(20), "CR");
        call(get("/api/v1/reports/msme-payables"), owner.bearer(), null, null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORT_MSME_OFF"));
        setting(owner, "party.msme_tracking_enabled", "true");
        call(get("/api/v1/reports/msme-payables"), owner.bearer(), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(1)).andExpect(jsonPath("$.bills[0].supplierName").value("Zeta Works"))
                .andExpect(jsonPath("$.bills[0].limitDays").value(15)).andExpect(jsonPath("$.bills[0].daysOverdue").value(5))
                .andExpect(jsonPath("$.overdueCount").value(1)).andExpect(jsonPath("$.overdueTotal").value("100.0000"));
        call(get("/api/v1/reports/msme-payables"), stranger.bearer(), null, null).andExpect(status().isUnprocessableEntity());
        setting(stranger, "party.msme_tracking_enabled", "true");
        call(get("/api/v1/reports/msme-payables"), stranger.bearer(), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.bills.length()").value(0));
        call(get("/api/v1/reports/msme-payables"), staff(owner, "BILLING_OPERATOR"), null, null).andExpect(status().isForbidden());
    }


    @Test
    void moreBankAccountsAndAUpiIdAreKeptWithinTheLimit() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "bankmany", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "bankmany2", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Omega Distributors", null);
        String url = "/api/v1/suppliers/" + supplier + "/bank-account";
        setting(owner, "party.bank_max_accounts", "3");

        call(post(url + "/accounts"), owner.bearer(), bankWithUpi("111122223333", "omega@okhdfc"), null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_PRIMARY_FIRST"));
        call(put(url), owner.bearer(), bankWithUpi(NUMBER, "Omega.Main@OkHdfc"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.account.upiId").value("omega.main@okhdfc")).andExpect(jsonPath("$.account.primary").value(true));
        call(put(url), owner.bearer(), bankWithUpi(NUMBER, "no spaces@bank"), "\"0\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_UPI_INVALID"));

        String added = call(post(url + "/accounts"), owner.bearer(), bankWithUpi("111122223333", null), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.others.length()").value(1)).andExpect(jsonPath("$.others[0].primary").value(false))
                .andExpect(jsonPath("$.others[0].accountLast4").value("3333")).andReturn().getResponse().getContentAsString();
        assertThat(added).doesNotContain("111122223333");
        String extra = JsonPath.read(added, "$.others[0].id");
        call(post(url + "/accounts"), owner.bearer(), bankWithUpi("444455556666", null), null).andExpect(status().isOk());
        call(post(url + "/accounts"), owner.bearer(), bankWithUpi("777788889999", null), null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_TOO_MANY"));
        call(get(url), stranger.bearer(), null, null).andExpect(status().isNotFound());
        call(post(url + "/accounts"), stranger.bearer(), bankWithUpi("111122223333", null), null).andExpect(status().isNotFound());
        call(delete(url + "/accounts/" + extra), stranger.bearer(), null, null).andExpect(status().isNotFound());

        // The extra account becomes the main one; the old main one can then be removed, the new main one cannot.
        call(post(url + "/accounts/" + extra + "/make-primary"), owner.bearer(), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountLast4").value("3333")).andExpect(jsonPath("$.others.length()").value(2));
        call(delete(url + "/accounts/" + extra), owner.bearer(), null, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_BANK_PRIMARY_KEPT"));
        String old = JsonPath.read(call(get(url), owner.bearer(), null, null).andReturn().getResponse().getContentAsString(), "$.others[0].id");
        call(delete(url + "/accounts/" + old), owner.bearer(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.others.length()").value(1));
        call(post(url + "/accounts"), staff(owner, "BILLING_OPERATOR"), bankWithUpi("111122223333", null), null).andExpect(status().isForbidden());

        // With approval on, an extra account waits like any change; the approver adds it.
        setting(owner, "party.bank_approval_enabled", "true");
        String pending = JsonPath.read(call(post(url + "/accounts"), owner.bearer(), bankWithUpi("999900001111", null), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.pending.kind").value("ADD")).andExpect(jsonPath("$.others.length()").value(1))
                .andReturn().getResponse().getContentAsString(), "$.pending.id");
        call(post(url + "/accounts/" + extra + "/make-primary"), owner.bearer(), null, null).andExpect(status().isOk());
        call(post(url + "/changes/" + pending + "/approve"), staff(owner, "OWNER"), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.others.length()").value(2)).andExpect(jsonPath("$.pending").doesNotExist());
    }

    @Test
    void remindersCanGoByEmailAndWhatsAppAndRepeatAfterTheDueDate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "remind3", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Sigma Chemist", null);
        String url = REMINDERS.replace("{id}", customer.toString());
        setting(owner, "party.payment_reminders_enabled", "true");
        when(emailSender.enabled()).thenReturn(true);
        when(whatsApp.enabled()).thenReturn(true);

        String full = "{\"daysBefore\":[2],\"viaInApp\":true,\"viaSms\":false,\"viaEmail\":true,\"viaWhatsapp\":true,\"whatsappOptIn\":true,\"overdueEveryDays\":7}";
        call(put(url), owner.bearer(), full, null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_REMINDER_PHONE_REQUIRED"));
        jdbc("update party set phone = '9876543210' where id = ?", owner, customer);
        call(put(url), owner.bearer(), full, null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_REMINDER_EMAIL_REQUIRED"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into party_contact (id, tenant_id, party_id, contact_type, person, email, mobile, created_at, updated_at)
                values (?, ?, ?, 'PRIMARY', 'Sigma Person', 'accounts@sigma.example', '9876543210', now(), now())""",
                Uuids.v7(), owner.tenantId(), customer));
        call(put(url), owner.bearer(), full.replace("\"whatsappOptIn\":true", "\"whatsappOptIn\":false"), null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_REMINDER_WHATSAPP_CONSENT_REQUIRED"));
        call(put(url), owner.bearer(), full.replace("\"overdueEveryDays\":7", "\"overdueEveryDays\":120"), null).andExpect(status().isBadRequest());
        call(put(url), owner.bearer(), full, null).andExpect(status().isOk()).andExpect(jsonPath("$.viaEmail").value(true))
                .andExpect(jsonPath("$.viaWhatsapp").value(true)).andExpect(jsonPath("$.overdueEveryDays").value(7));

        // Due in 2 days (rule day) and one 15 days late (the second weekly repeat: 14).
        openBill(owner, customer, "E-1", TODAY.minusDays(10), TODAY.plusDays(2), "DR");
        openBill(owner, customer, "E-2", TODAY.minusDays(45), TODAY.minusDays(15), "DR");
        int first = TenantContext.callAs(owner.tenantId(), owner.userId(), runner::run);
        int second = TenantContext.callAs(owner.tenantId(), owner.userId(), runner::run);
        assertThat(first).isEqualTo(2);
        assertThat(second).isZero();
        verify(emailSender, times(2)).send(org.mockito.ArgumentMatchers.argThat(m -> m != null && m.subject().startsWith("Payment reminder")));
        verify(whatsApp, times(2)).send(any(WhatsAppSender.OutgoingWhatsApp.class));
        assertThat(count(owner, "select count(*) from party_reminder_sent where days_before = -14")).isEqualTo(1);
    }

    @Test
    void theUdyamCertificateIsUploadedDownloadedAndRemoved() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "udyam", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "udyam2", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Tau Works", null);
        String url = "/api/v1/parties/" + supplier + "/udyam-certificate";
        byte[] pdf = "%PDF-1.4 synthetic".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        var file = new org.springframework.mock.web.MockMultipartFile("file", "udyam.pdf", "application/pdf", pdf);

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(org.springframework.http.HttpMethod.PUT, url).file(file)
                .header("Authorization", owner.bearer())).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PARTY_UDYAM_REQUIRED"));
        call(put("/api/v1/parties/" + supplier + "/tax"), owner.bearer(), tax(null, false, null, "SMALL", "UDYAM-TN-00-0000003", null), "\"0\"").andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(org.springframework.http.HttpMethod.PUT, url).file(file)
                .header("Authorization", owner.bearer())).andExpect(status().isNoContent());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(org.springframework.http.HttpMethod.PUT, url).file(file)
                .header("Authorization", stranger.bearer())).andExpect(status().isNotFound());
        call(get("/api/v1/parties/" + supplier + "/tax"), owner.bearer(), null, null).andExpect(jsonPath("$.hasUdyamCertificate").value(true));
        var body = mvc.perform(get(url).header("Authorization", owner.bearer())).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(body).isEqualTo(pdf);
        mvc.perform(get(url).header("Authorization", stranger.bearer())).andExpect(status().isNotFound());
        call(delete(url), staff(owner, "BILLING_OPERATOR"), null, null).andExpect(status().isForbidden());
        call(delete(url), owner.bearer(), null, null).andExpect(status().isNoContent());
        mvc.perform(get(url).header("Authorization", owner.bearer())).andExpect(status().isNotFound());
    }

    private static String bankWithUpi(String number, String upi) {
        return """
                {"holderName":"Omega Distributors","ifsc":"HDFC0001234","accountNumber":"%s","confirmAccountNumber":"%s","upiId":%s}"""
                .formatted(number, number, q(upi));
    }

    private static String bank() {
        return """
                {"holderName":"Alpha Distributors","ifsc":"HDFC0001234","accountNumber":"%s","confirmAccountNumber":"%s"}"""
                .formatted(NUMBER, NUMBER);
    }

    private static String tax(String pan, boolean tds, String section, String category, String udyam, Integer agreement) {
        return """
                {"pan":%s,"relatedParty":false,"tdsApplicable":%s,"tdsSection":%s,"msmeCategory":%s,"udyamNo":%s,"msmeAgreementDays":%s}"""
                .formatted(q(pan), tds, q(tds ? (section == null ? "" : section) : null),
                        q(category), q(udyam), agreement);
    }

    private static String reminder(String days, boolean inApp, boolean sms) {
        return "{\"daysBefore\":%s,\"viaInApp\":%s,\"viaSms\":%s,\"viaEmail\":false,\"viaWhatsapp\":false,\"whatsappOptIn\":false}".formatted(days, inApp, sms);
    }

    private static String q(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }

    @Test
    void whatsappConsentIsRecordedWithoutRemindersAndIsPerBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "waconsent", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "waconsent2", "items-terms");
        UUID customer = party(owner, "CUSTOMER", "Delta Stores", null);
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update party set phone = '9876543210' where id = ?", customer));
        String url = CONSENT.replace("{id}", customer.toString());

        call(put(url), stranger.bearer(), "{\"agreed\":true}", null).andExpect(status().isNotFound());
        call(put(url), owner.bearer(), "{}", null).andExpect(status().isBadRequest());
        call(put(url), owner.bearer(), "{\"agreed\":true}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.whatsappOptIn").value(true)).andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.featureOn").value(false));
        call(put(url), owner.bearer(), "{\"agreed\":false}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.whatsappOptIn").value(false));
    }

    private UUID party(SignedUp who, String type, String name, String gstin) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, gstin, credit_days, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, 0, true, now(), now())""", id, who.tenantId(), type, name, gstin));
        return id;
    }

    private void openBill(SignedUp who, UUID party, String no, LocalDate billDate, LocalDate due, String side) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party_opening_bill (id, tenant_id, party_id, bill_no, bill_date, due_date, amount, side,
                                                created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 100, ?, now(), now())""", Uuids.v7(), who.tenantId(), party, no, billDate, due, side));
    }

    private void jdbc(String sql, SignedUp who, Object... args) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, args));
    }

    private int count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }

    private void setting(SignedUp who, String key, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())", who.tenantId(), key, value));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String body, String ifMatch) throws Exception {
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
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

    @Autowired
    PaymentReminderRunner runner;

    @MockitoBean
    ReferenceLookup reference;

    @MockitoBean
    EmailSender emailSender;

    @MockitoBean
    SmsSender sms;

    @MockitoBean
    WhatsAppSender whatsApp;
}
