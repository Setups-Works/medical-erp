package com.setupsworks.marunthagam.modules.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** ENG-02: the link goes out with the bill only when switched on, the customer answers once, staff follow up, nobody else sees it. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false",
        "meno.crm.feedback.link-base=https://shop.example.test/feedback/?t="
})
@AutoConfigureMockMvc
class FeedbackIntegrationTest {

    private static final String URL = "/api/v1/crm/feedback";
    private static final String PUBLIC = "/api/v1/public/feedback/";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwords;
    @MockitoBean
    WhatsAppSender whatsapp;

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwords.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    /** A posted bill for a customer who agreed to WhatsApp messages. */
    private UUID bill(SignedUp owner, String docNo) {
        UUID company = Uuids.v7(), branch = Uuids.v7(), fy = Uuids.v7(), party = Uuids.v7(), invoice = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, is_primary, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', ?, ?, ?)", company, owner.tenantId(), docNo.endsWith("1"), now, now);
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', ?, ?, '1 Test Street', '600001', 'Chennai', '33', ?, ?)", branch, owner.tenantId(), company, "M" + docNo.substring(docNo.length() - 1), docNo.endsWith("1"), now, now);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', ?, ?)", fy, owner.tenantId(), company, now, now);
            jdbc.update("insert into party (id, tenant_id, party_type, name, phone, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', ?, ?, true, ?, ?)", party, owner.tenantId(), "Ravi " + docNo, "987654321" + docNo.substring(docNo.length() - 1), now, now);
            jdbc.update("insert into party_reminder_rule (tenant_id, party_id, days_before, via_in_app, whatsapp_opt_in, created_at, updated_at) values (?, ?, '{3}', true, true, ?, ?)", owner.tenantId(), party, now, now);
            jdbc.update("insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, party_id, doc_no, doc_date, status, posted_at, grand_total, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, current_date, 'POSTED', now(), 112, ?, ?)", invoice, owner.tenantId(), branch, company, fy, party, docNo, now, now);
            return null;
        });
        return invoice;
    }

    private void template(SignedUp owner, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into whatsapp_template (id, tenant_id, name, language, category, status, created_at, updated_at) values (?, ?, ?, 'en', 'UTILITY', 'APPROVED', ?, ?)", Uuids.v7(), owner.tenantId(), name, now, now));
    }

    private String share(SignedUp owner, UUID invoice) throws Exception {
        return mvc.perform(post("/api/v1/crm/invoice-shares").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"invoiceId\":\"" + invoice + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void theLinkGoesWithTheBillAndTheCustomerAnswersOnce() throws Exception {
        when(whatsapp.enabled()).thenReturn(true);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "fb-a", "crm-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "fb-b", "crm-terms");
        template(owner, "bill_ready");
        template(owner, "bill_with_feedback");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into crm_message_setting (tenant_id, invoice_template, updated_at) values (?, 'bill_ready', now())", owner.tenantId()));
        UUID invoice = bill(owner, "INV/1");

        // Off by default; switching on needs an approved template and sane limits.
        mvc.perform(get(URL + "/settings").header("Authorization", owner.bearer())).andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.linkDays").value(30));
        String settings = "{\"enabled\":%s,\"template\":%s,\"linkDays\":%d,\"question\":\"How was your visit?\"}";
        mvc.perform(put(URL + "/settings").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(settings.formatted(true, "null", 30))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("template"));
        mvc.perform(put(URL + "/settings").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(settings.formatted(true, "\"nope\"", 30))).andExpect(status().isBadRequest());
        mvc.perform(put(URL + "/settings").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(settings.formatted(false, "null", 0))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("linkDays"));
        mvc.perform(put(URL + "/settings").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON).content(settings.formatted(true, "\"bill_with_feedback\"", 30))).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));

        assertThat((boolean) JsonPath.read(share(owner, invoice), "$.sent")).isTrue();
        ArgumentCaptor<WhatsAppSender.OutgoingWhatsApp> sent = ArgumentCaptor.forClass(WhatsAppSender.OutgoingWhatsApp.class);
        verify(whatsapp).send(sent.capture());
        assertThat(sent.getValue().template()).isEqualTo("bill_with_feedback");
        assertThat(sent.getValue().parameters()).hasSize(4);
        String link = sent.getValue().parameters().get(3);
        assertThat(link).startsWith("https://shop.example.test/feedback/?t=");
        String token = link.substring(link.indexOf("?t=") + 3);
        // Sharing again keeps the same link and sends nothing more.
        share(owner, invoice);
        verify(whatsapp).send(any());

        // The customer, with no account.
        mvc.perform(get(PUBLIC + token)).andExpect(status().isOk()).andExpect(jsonPath("$.billNo").value("INV/1")).andExpect(jsonPath("$.submitted").value(false)).andExpect(jsonPath("$.question").value("How was your visit?"));
        mvc.perform(get(PUBLIC + "0".repeat(32))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CRM_FEEDBACK_LINK_NOT_FOUND"));
        mvc.perform(get(PUBLIC + "short")).andExpect(status().isNotFound());
        mvc.perform(post(PUBLIC + token).contentType(MediaType.APPLICATION_JSON).content("{\"rating\":6}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("rating"));
        mvc.perform(post(PUBLIC + token).contentType(MediaType.APPLICATION_JSON).content("{\"rating\":4,\"comment\":\"%s\"}".formatted("x".repeat(1001)))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("comment"));
        String answer = "{\"rating\":2,\"comment\":\"Long wait at the counter\"}";
        mvc.perform(post(PUBLIC + token).contentType(MediaType.APPLICATION_JSON).content(answer)).andExpect(status().isOk()).andExpect(jsonPath("$.submitted").value(true));
        mvc.perform(post(PUBLIC + token).contentType(MediaType.APPLICATION_JSON).content(answer)).andExpect(status().isOk());
        mvc.perform(post(PUBLIC + token).contentType(MediaType.APPLICATION_JSON).content("{\"rating\":5}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CRM_FEEDBACK_ALREADY_SENT"));

        String list = mvc.perform(get(URL).header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.sent").value(1)).andExpect(jsonPath("$.summary.received").value(1)).andExpect(jsonPath("$.summary.average").value("2.0"))
                .andExpect(jsonPath("$.summary.byRating[1]").value(1)).andExpect(jsonPath("$.items[0].customerName").value("Ravi INV/1")).andExpect(jsonPath("$.items[0].status").value("NEW")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(list, "$.items[0].id");
        mvc.perform(get(URL + "?maxRating=1").header("Authorization", owner.bearer())).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(URL + "?maxRating=9").header("Authorization", owner.bearer())).andExpect(status().isBadRequest());
        mvc.perform(get(URL + "?status=BOGUS").header("Authorization", owner.bearer())).andExpect(status().isBadRequest());

        mvc.perform(put(URL + "/" + id).header("Authorization", owner.bearer()).header("If-Match", "\"9\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}")).andExpect(status().isConflict());
        mvc.perform(put(URL + "/" + id).header("Authorization", owner.bearer()).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\",\"staffNote\":\"Called the customer\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"));

        // Another business sees none of it.
        mvc.perform(get(URL).header("Authorization", other.bearer())).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.sent").value(0));
        mvc.perform(put(URL + "/" + id).header("Authorization", other.bearer()).header("If-Match", "\"2\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SEEN\"}")).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/settings").header("Authorization", other.bearer())).andExpect(jsonPath("$.enabled").value(false));

        // Permissions: a counter operator reads nothing; a branch manager reads and follows up.
        String billing = staff(owner, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/settings").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(put(URL + "/" + id).header("Authorization", billing).header("If-Match", "\"2\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SEEN\"}")).andExpect(status().isForbidden());
        mvc.perform(get(URL).header("Authorization", staff(owner, "BRANCH_MANAGER"))).andExpect(status().isOk());

        // A closed link says so, without showing anything.
        UUID second = bill(owner, "INV/2");
        share(owner, second);
        ArgumentCaptor<WhatsAppSender.OutgoingWhatsApp> two = ArgumentCaptor.forClass(WhatsAppSender.OutgoingWhatsApp.class);
        verify(whatsapp, org.mockito.Mockito.times(2)).send(two.capture());
        String t2 = two.getValue().parameters().get(3).split("\\?t=")[1];
        TenantContext.runAsSystem(() -> jdbc.update("update crm_feedback set expires_at = now() - interval '1 minute' where invoice_id = ?", second));
        mvc.perform(get(PUBLIC + t2)).andExpect(status().isGone()).andExpect(jsonPath("$.code").value("CRM_FEEDBACK_LINK_EXPIRED"));
    }
}
