package com.setupsworks.marunthagam.modules.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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

/** NTF-06: reminders only with consent, sent once per dose time inside the grace period, medicine sealed and named only if the business chose so, withdrawn consent erases it. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false",
        "meno.security.vault.wrapping-keyring=k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "meno.security.vault.key-id=k1",
        "meno.crm.dose.cron=-",
        "meno.crm.dose.grace-minutes=30"
})
@AutoConfigureMockMvc
class DoseReminderIntegrationTest {

    private static final String URL = "/api/v1/crm/dose-reminders";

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
    @Autowired
    PlatformTransactionManager manager;
    @Autowired
    com.setupsworks.marunthagam.modules.crm.service.DoseReminderService service;
    private TransactionTemplate tx;

    @org.junit.jupiter.api.BeforeEach
    void transactions() {
        tx = new TransactionTemplate(manager);
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwords.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private UUID customer(SignedUp owner, String name, String phone, boolean optIn, String type) {
        UUID party = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into party (id, tenant_id, party_type, name, phone, is_active, created_at, updated_at) values (?, ?, ?, ?, ?, true, ?, ?)", party, owner.tenantId(), type, name, phone, now, now);
            jdbc.update("insert into party_reminder_rule (tenant_id, party_id, days_before, via_in_app, whatsapp_opt_in, created_at, updated_at) values (?, ?, '{3}', true, ?, ?, ?)", owner.tenantId(), party, optIn, now, now);
            return null;
        });
        return party;
    }

    private static String plan(UUID id, UUID party, String medicine, String times, LocalDate end, boolean consent, String by) {
        return "{\"id\":\"%s\",\"partyId\":\"%s\",\"medicine\":\"%s\",\"times\":%s,\"endDate\":\"%s\",\"consent\":%s,\"consentGivenBy\":\"%s\"}".formatted(id, party, medicine, times, end, consent, by);
    }

    @Test
    void remindersNeedConsentGoOnceAndStopWhenWithdrawn() throws Exception {
        when(whatsapp.enabled()).thenReturn(true);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dose-a", "crm-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "dose-b", "crm-terms");
        String b = owner.bearer();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into whatsapp_template (id, tenant_id, name, language, category, status, created_at, updated_at) values (?, ?, 'dose_time', 'en', 'UTILITY', 'APPROVED', ?, ?)", Uuids.v7(), owner.tenantId(), now, now));
        UUID patient = customer(owner, "Meena", "9876500001", true, "CUSTOMER");
        UUID silent = customer(owner, "Kumar", "9876500002", false, "CUSTOMER");
        UUID supplier = customer(owner, "Pharma Dist", "9876500003", true, "SUPPLIER");

        mvc.perform(get(URL + "/settings").header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.sealingReady").value(true));
        String settings = "{\"enabled\":true,\"template\":%s,\"nameMedicine\":%s}";
        mvc.perform(put(URL + "/settings").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(settings.formatted("null", false))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("template"));
        mvc.perform(put(URL + "/settings").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(settings.formatted("\"nope\"", false))).andExpect(status().isBadRequest());

        ZonedDateTime time = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"));
        LocalDate end = time.toLocalDate().plusDays(5);
        String due = "%02d:%02d".formatted(time.getHour(), time.getMinute());
        UUID id = Uuids.v7();
        // Nothing without the patient's yes, only for a customer, within sensible limits.
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, "Metformin", "[\"" + due + "\"]", end, false, "PATIENT"))).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CRM_DOSE_CONSENT_REQUIRED"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, "Metformin", "[\"" + due + "\"]", end, true, "SOMEONE"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("consentGivenBy"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, supplier, "Metformin", "[\"" + due + "\"]", end, true, "PATIENT"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("partyId"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, " ", "[\"" + due + "\"]", end, true, "PATIENT"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("medicine"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, "Metformin", "[\"8am\"]", end, true, "PATIENT"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("times"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, "Metformin", "[\"" + due + "\"]", time.toLocalDate().minusDays(1), true, "PATIENT"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("endDate"));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, "Metformin", "[\"" + due + "\"]", end, true, "PATIENT"))).andExpect(status().isCreated()).andExpect(jsonPath("$.medicine").value("Metformin")).andExpect(jsonPath("$.whatsappConsent").value(true));
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(id, patient, "Metformin", "[\"" + due + "\"]", end, true, "PATIENT"))).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id.toString()));
        // Sealed at rest: the name is nowhere in the clear.
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from crm_dose_plan where id = ? and medicine_ciphertext is not null and encode(medicine_ciphertext, 'escape') not like '%Metformin%'", Long.class, id))).isEqualTo(1L);
        mvc.perform(post(URL).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(plan(Uuids.v7(), silent, "Atorvastatin", "[\"" + due + "\"]", end, true, "GUARDIAN"))).andExpect(status().isCreated()).andExpect(jsonPath("$.whatsappConsent").value(false));
        mvc.perform(get(URL + "?q=meena").header("Authorization", b)).andExpect(jsonPath("$.totalItems").value(1));

        // Off: nothing goes. On: one message for the consenting patient, none for the one with no WhatsApp yes, and no repeat.
        reminders(owner);
        verify(whatsapp, never()).send(any());
        mvc.perform(put(URL + "/settings").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(settings.formatted("\"dose_time\"", false))).andExpect(status().isOk());
        reminders(owner);
        ArgumentCaptor<WhatsAppSender.OutgoingWhatsApp> sent = ArgumentCaptor.forClass(WhatsAppSender.OutgoingWhatsApp.class);
        verify(whatsapp).send(sent.capture());
        assertThat(sent.getValue().parameters()).containsExactly("Meena", "your medicine", due);
        reminders(owner);
        verify(whatsapp).send(any());
        mvc.perform(get(URL + "/" + id + "/messages").header("Authorization", b)).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("SENT"));
        mvc.perform(get(URL).header("Authorization", b)).andExpect(jsonPath("$.items[?(@.patientName=='Meena')].lastSentAt").isNotEmpty());

        // A time long past is not sent late.
        String old = "%02d:%02d".formatted(time.minusHours(2).getHour(), time.minusHours(2).getMinute());
        String listed = mvc.perform(get(URL + "?q=meena").header("Authorization", b)).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(listed, "$.items[0].version")).longValue();
        String change = "{\"medicine\":\"Metformin\",\"times\":[\"%s\"],\"endDate\":\"%s\",\"active\":true}";
        mvc.perform(put(URL + "/" + id).header("Authorization", b).header("If-Match", "\"" + (version + 3) + "\"").contentType(MediaType.APPLICATION_JSON).content(change.formatted(old, end))).andExpect(status().isConflict());
        mvc.perform(put(URL + "/" + id).header("Authorization", b).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(change.formatted(old, end))).andExpect(status().isOk()).andExpect(jsonPath("$.times[0]").value(old));
        reminders(owner);
        verify(whatsapp).send(any());

        // Another business sees nothing and can change nothing.
        mvc.perform(get(URL).header("Authorization", other.bearer())).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(URL + "/" + id + "/messages").header("Authorization", other.bearer())).andExpect(status().isNotFound());
        mvc.perform(post(URL + "/" + id + "/withdraw").header("Authorization", other.bearer())).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/suggestions?partyId=" + patient).header("Authorization", other.bearer())).andExpect(status().isBadRequest());
        mvc.perform(get(URL + "/suggestions?partyId=" + patient).header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        // Withdrawal: stops, erases the name, and can't be edited back.
        mvc.perform(post(URL + "/" + id + "/withdraw").header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.medicine").doesNotExist()).andExpect(jsonPath("$.withdrawnAt").isNotEmpty());
        mvc.perform(post(URL + "/" + id + "/withdraw").header("Authorization", b)).andExpect(status().isOk());
        mvc.perform(put(URL + "/" + id).header("Authorization", b).header("If-Match", "\"9\"").contentType(MediaType.APPLICATION_JSON).content(change.formatted(due, end))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CRM_DOSE_WITHDRAWN"));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'DOSE_PLAN' and summary ilike '%Metformin%'", Long.class, owner.tenantId()))).isZero();

        // Permissions.
        String billing = staff(owner, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(post(URL + "/" + id + "/withdraw").header("Authorization", billing)).andExpect(status().isForbidden());
        mvc.perform(get(URL).header("Authorization", staff(owner, "PHARMACIST"))).andExpect(status().isOk());
    }

    private void reminders(SignedUp owner) {
        TenantContext.callAs(owner.tenantId(), null, () -> tx.execute(s -> ReflectionTestUtils.invokeMethod(service, "sendDue", owner.tenantId())));
    }
}
