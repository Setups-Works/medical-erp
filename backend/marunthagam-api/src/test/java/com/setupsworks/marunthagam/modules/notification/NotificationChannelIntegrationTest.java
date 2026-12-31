package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Channel choices for alerts (ADM-04) on PostgreSQL 17: opt-in, unavailable channels cannot be switched on, email goes
 * out only for those who opted in and only once the business allows alert email, permissions and no leakage between
 * businesses. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "spring.mail.host=mail.invalid"
})
@AutoConfigureMockMvc
class NotificationChannelIntegrationTest {

    private static final String URL = "/api/v1/notification-channels";
    private static final String OFF = "{\"enabled\":false}";
    private static final String ON = "{\"enabled\":true}";

    @Test
    void channelsAreOptInAndOnlyAvailableOnesCanBeSwitchedOn() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chanown", "items-terms");
        call(get(URL), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.channels.length()").value(3))
                .andExpect(jsonPath("$.channels[0].code").value("EMAIL"))
                .andExpect(jsonPath("$.channels[0].available").value(false))
                .andExpect(jsonPath("$.channels[2].code").value("WHATSAPP"))
                .andExpect(jsonPath("$.channels[2].available").value(false))
                .andExpect(jsonPath("$.channels[2].unavailableReason").exists());
        call(get(URL + "/mine"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts.length()").value(8))
                .andExpect(jsonPath("$.alerts[0].channels").isEmpty());

        // Email can't be switched on until the business allows alert email; WhatsApp and SMS have no provider.
        call(put(URL + "/mine/LOW_STOCK/EMAIL"), owner.bearer(), ON).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_CHANNEL_DISABLED"));
        call(put(URL + "/mine/LOW_STOCK/WHATSAPP"), owner.bearer(), ON).andExpect(status().isConflict());
        call(put(URL + "/mine/LOW_STOCK/SMS"), owner.bearer(), ON).andExpect(status().isConflict());
        call(put(URL + "/roles/PHARMACIST/LOW_STOCK/WHATSAPP"), owner.bearer(), ON).andExpect(status().isConflict());
        // Switching off is always fine.
        call(put(URL + "/mine/LOW_STOCK/WHATSAPP"), owner.bearer(), OFF).andExpect(status().isOk());

        call(put(URL + "/mine/NOPE/EMAIL"), owner.bearer(), ON).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_RULE_UNKNOWN"));
        call(put(URL + "/mine/LOW_STOCK/FAX"), owner.bearer(), ON).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_CHANNEL_UNKNOWN"));
        call(put(URL + "/roles/NOPE/LOW_STOCK/EMAIL"), owner.bearer(), OFF).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_ROLE_UNKNOWN"));
        call(put(URL + "/mine/LOW_STOCK/EMAIL"), owner.bearer(), "{}").andExpect(status().isBadRequest());
    }

    @Test
    void emailGoesOnlyToThoseWhoOptedInAndOnlyOnceAllowed() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "chana", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "chanb", "items-terms");
        Staff pharmacist = staff(a, "PHARMACIST");
        Staff cashier = staff(a, "BILLING_OPERATOR");
        Staff other = staff(b, "PHARMACIST");

        mvc.perform(put("/api/v1/email-settings").header("Authorization", a.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"invoices\":true,\"reports\":true,\"alerts\":true}"))
                .andExpect(status().isOk());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.channels[0].available").value(true));
        call(get(URL), b.bearer(), null).andExpect(jsonPath("$.channels[0].available").value(false));

        call(put(URL + "/roles/PHARMACIST/LOW_STOCK/EMAIL"), a.bearer(), ON).andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts[0].roles[?(@.role=='PHARMACIST')].channels[0]").value("EMAIL"));
        call(put(URL + "/roles/PHARMACIST/LOW_STOCK/EMAIL"), a.bearer(), ON).andExpect(status().isOk()); // repeat is fine
        call(put(URL + "/mine/NEAR_EXPIRY/EMAIL"), cashier.bearer(), ON).andExpect(status().isOk());

        Mockito.clearInvocations(emailSender);
        assertThat(send(a, pharmacist.id(), "LOW_STOCK")).isNotNull();
        verify(emailSender, times(1)).send(any());

        Mockito.clearInvocations(emailSender);
        send(a, cashier.id(), "LOW_STOCK"); // their role did not opt in for this alert
        send(a, pharmacist.id(), "NEAR_EXPIRY"); // another alert
        send(a, pharmacist.id(), "OTHER_NOTICE"); // not an alert rule
        verify(emailSender, never()).send(any());
        send(a, cashier.id(), "NEAR_EXPIRY");
        verify(emailSender, times(1)).send(any());

        // The other business: not allowed there, and A's choices are invisible.
        call(put(URL + "/roles/PHARMACIST/LOW_STOCK/EMAIL"), b.bearer(), ON).andExpect(status().isConflict());
        call(get(URL + "/roles"), b.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts[0].roles[?(@.role=='PHARMACIST')].channels[0]").doesNotExist());
        Mockito.clearInvocations(emailSender);
        send(b, other.id(), "LOW_STOCK");
        verify(emailSender, never()).send(any());

        // Switching off stops it.
        call(put(URL + "/roles/PHARMACIST/LOW_STOCK/EMAIL"), a.bearer(), OFF).andExpect(status().isOk());
        send(a, pharmacist.id(), "LOW_STOCK");
        verify(emailSender, never()).send(any());
    }

    @Test
    void roleChoicesNeedThePermissionButOwnChoicesDoNot() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "chanperm", "items-terms");
        Staff pharmacist = staff(a, "PHARMACIST");
        call(get(URL + "/roles"), pharmacist.bearer(), null).andExpect(status().isForbidden());
        call(put(URL + "/roles/PHARMACIST/LOW_STOCK/EMAIL"), pharmacist.bearer(), OFF).andExpect(status().isForbidden());
        call(get(URL + "/mine"), pharmacist.bearer(), null).andExpect(status().isOk());
        mvc.perform(get(URL + "/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private record Staff(UUID id, String bearer) {
    }

    private UUID send(SignedUp who, UUID userId, String kind) {
        return TenantContext.callAs(who.tenantId(), who.userId(),
                () -> notifier.notify(userId, new Notice(kind, Severity.INFO, "Test", null, null)));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private Staff staff(SignedUp owner, String... roles) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser saved = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(
                owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(roles),
                Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new Staff(saved.getId(), "Bearer " + JsonPath.read(res, "$.accessToken"));
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    InAppNotifier notifier;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
