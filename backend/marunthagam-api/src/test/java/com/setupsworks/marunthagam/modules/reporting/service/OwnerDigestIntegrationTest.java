package com.setupsworks.marunthagam.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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

/** Owner daily digest (NTF-07) on PostgreSQL 17: settings and every rule, preview, send now by email and WhatsApp, the scheduled send once a day as the saver, permissions and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=od-terms",
        "meno.whatsapp.provider=log"
})
@AutoConfigureMockMvc
class OwnerDigestIntegrationTest {

    private static final String URL = "/api/v1/owner-digest";
    private static final String ALL = "[\"SALES\",\"COLLECTIONS\",\"PURCHASES\",\"CASH\",\"LOW_STOCK\",\"NEAR_EXPIRY\",\"OVERDUE\",\"EXCEPTIONS\"]";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private OwnerDigestJob job;
    @MockitoBean
    private EmailSender email;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private static String body(boolean enabled, int hour, String sections, boolean viaEmail, String emails, boolean viaWa, String numbers) {
        return "{\"enabled\":%s,\"sendHour\":%d,\"sections\":%s,\"viaEmail\":%s,\"emailTo\":%s,\"viaWhatsapp\":%s,\"whatsappTo\":%s}".formatted(enabled, hour, sections, viaEmail, emails, viaWa, numbers);
    }

    @Test
    void theOwnerSetsUpPreviewsAndSendsTheDigestAndItGoesOncePerDay() throws Exception {
        when(email.enabled()).thenReturn(true);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "digest", "od-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "digest2", "od-terms");
        String b = owner.bearer();

        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(false)).andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.sendHour").value(20)).andExpect(jsonPath("$.sectionOptions.length()").value(8))
                .andExpect(jsonPath("$.emailReady").value(true)).andExpect(jsonPath("$.whatsappReady").value(true)).andExpect(jsonPath("$.canManage").value(true));
        call(post(URL + "/send"), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DIGEST_NOT_SET_UP"));

        // Rules.
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 24, ALL, true, "[\"a@b.test\"]", false, "[]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("sendHour"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 20, "[]", true, "[\"a@b.test\"]", false, "[]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("sections"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 20, "[\"NOPE\"]", true, "[\"a@b.test\"]", false, "[]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("sections"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 20, ALL, true, "[\"nope\"]", false, "[]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("emailTo"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 20, ALL, false, "[]", true, "[\"12345\"]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("whatsappTo"));
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 20, ALL, true, "[]", false, "[]")), b).andExpect(status().isBadRequest());

        // Save (first save needs no If-Match; the next does), the same recipients once.
        String saved = call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 0, ALL, true, "[\"Boss@Firm.test\",\"boss@firm.test\"]", true, "[\"9876543210\"]")), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true)).andExpect(jsonPath("$.emailTo.length()").value(1)).andExpect(jsonPath("$.emailTo[0]").value("boss@firm.test")).andExpect(jsonPath("$.whatsappTo[0]").value("9876543210")).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(saved, "$.version")).longValue();
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(true, 0, ALL, true, "[\"boss@firm.test\"]", false, "[]")), b).andExpect(status().isConflict());
        call(put(URL).header("If-Match", "\"" + (version + 4) + "\"").contentType(MediaType.APPLICATION_JSON).content(body(true, 0, ALL, true, "[\"boss@firm.test\"]", false, "[]")), b).andExpect(status().isConflict());

        // Preview: one line per chosen section, the day's figures as the owner sees them.
        call(get(URL + "/preview"), b).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(8)).andExpect(jsonPath("$.subject").value(org.hamcrest.Matchers.startsWith("Daily digest")))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("Your day on"))).andExpect(jsonPath("$.lines[3].code").value("CASH")).andExpect(jsonPath("$.lines[3].available").value(true));

        // Send now: one email and one WhatsApp message, both logged.
        call(post(URL + "/send"), b).andExpect(status().isOk()).andExpect(jsonPath("$.sent").value(2)).andExpect(jsonPath("$.failed").value(0)).andExpect(jsonPath("$.runs[0].channel").value("EMAIL")).andExpect(jsonPath("$.runs[0].to").value("b***@firm.test"))
                .andExpect(jsonPath("$.runs[1].to").value("******3210"));
        assertThat(sentToBoss()).isEqualTo(1L);
        call(get(URL + "/runs"), b).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].trigger").value("MANUAL"));

        // The scheduled send: once a day, as the person who saved it, whatever the number of passes.
        job.run();
        job.run();
        assertThat(sentToBoss()).isEqualTo(2L);
        call(get(URL + "/runs"), b).andExpect(jsonPath("$.totalItems").value(4));
        call(get(URL), b).andExpect(jsonPath("$.lastSentFor").isNotEmpty());

        // Switched off: nothing goes. Email not set up: the run says so.
        String v2 = JsonPath.read(call(get(URL), b).andReturn().getResponse().getContentAsString(), "$.version").toString();
        call(put(URL).header("If-Match", "\"" + v2 + "\"").contentType(MediaType.APPLICATION_JSON).content(body(false, 0, ALL, true, "[\"boss@firm.test\"]", false, "[]")), b).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        TenantContext.runAsSystem(() -> jdbc.update("update owner_digest set last_sent_for = null where tenant_id = ?", owner.tenantId()));
        job.run();
        assertThat(sentToBoss()).isEqualTo(2L);
        when(email.enabled()).thenReturn(false);
        call(post(URL + "/send"), b).andExpect(jsonPath("$.failed").value(1)).andExpect(jsonPath("$.runs[0].message").value("Email is not set up for this system."));

        // Another business sees none of it.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.saved").value(false));
        call(get(URL + "/runs"), other.bearer()).andExpect(jsonPath("$.totalItems").value(0));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'OWNER_DIGEST'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(4L);
    }

    @Test
    void onlyTheOwnerSeesAndChangesIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "digestperm", "od-terms");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL), manager).andExpect(status().isForbidden());
        call(get(URL + "/preview"), manager).andExpect(status().isForbidden());
        call(get(URL + "/runs"), manager).andExpect(status().isForbidden());
        call(post(URL + "/send"), manager).andExpect(status().isForbidden());
        call(put(URL).contentType(MediaType.APPLICATION_JSON).content(body(false, 20, ALL, true, "[]", false, "[]")), manager).andExpect(status().isForbidden());
    }

    /** The digest emails the owner's address got (sign-up also sends verification mail through the same mock). */
    private long sentToBoss() {
        var sent = org.mockito.ArgumentCaptor.forClass(EmailSender.OutgoingEmail.class);
        verify(email, org.mockito.Mockito.atLeast(0)).send(sent.capture());
        return sent.getAllValues().stream().filter(m -> m.to().equals("boss@firm.test") && m.subject().startsWith("Daily digest")).count();
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String address = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), address, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(address)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
