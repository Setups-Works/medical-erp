package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.notification.service.EmailSettingService;
import com.setupsworks.marunthagam.modules.notification.service.EmailSettingService.Kind;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Email notification settings (NTF-02) on PostgreSQL 17: off until the owner saves, field rules, optimistic locking,
 * the test email (own sender name, throttled), who may use the page (owner only) and no leakage between businesses.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class EmailSettingIntegrationTest {

    private static final String URL = "/api/v1/email-settings";
    private static final String ALL_ON = "{\"enabled\":true,\"senderName\":\"Green Cross Pharmacy\","
            + "\"replyTo\":\"Billing@GreenCross.test \",\"invoices\":true,\"reports\":false,\"alerts\":true}";

    @Test
    void offUntilSavedThenSavedTrimmedAndVersioned() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "emailown", "items-terms");
        String auth = owner.bearer();
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.invoices").value(true))
                .andExpect(jsonPath("$.customised").value(false)).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.serverConfigured").value(false)).andExpect(jsonPath("$.senderNameMax").value(60));
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> settings.allows(Kind.INVOICES)))
                .isFalse();

        // Saving what is already in force changes nothing.
        save(auth, "0", "{\"enabled\":false,\"invoices\":true,\"reports\":true,\"alerts\":true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));

        mvc.perform(put(URL).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(ALL_ON))
                .andExpect(status().isPreconditionRequired());
        save(auth, "0", ALL_ON).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.senderName").value("Green Cross Pharmacy"))
                .andExpect(jsonPath("$.replyTo").value("billing@greencross.test"))
                .andExpect(jsonPath("$.reports").value(false)).andExpect(jsonPath("$.customised").value(true));
        save(auth, "0", ALL_ON).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        // Same again: no new version.
        save(auth, "1", ALL_ON).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        // Blank sender name and reply-to mean none.
        save(auth, "1", "{\"enabled\":true,\"senderName\":\"  \",\"replyTo\":\"\",\"invoices\":true,"
                + "\"reports\":true,\"alerts\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.senderName").doesNotExist()).andExpect(jsonPath("$.replyTo").doesNotExist())
                .andExpect(jsonPath("$.version").value(2));

        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> settings.allows(Kind.REPORTS)))
                .isTrue();
        save(auth, "2", "{\"enabled\":true,\"invoices\":true,\"reports\":false,\"alerts\":true}")
                .andExpect(status().isOk());
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> settings.allows(Kind.REPORTS)))
                .isFalse();
        assertThat(TenantContext.callAs(owner.tenantId(), owner.userId(), () -> settings.allows(Kind.ALERTS)))
                .isTrue();
    }

    @Test
    void fieldRulesAreChecked() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "emailchk", "items-terms");
        String auth = owner.bearer();
        String tail = ",\"invoices\":true,\"reports\":true,\"alerts\":true}";
        save(auth, "0", "{\"enabled\":true,\"senderName\":\"A\"" + tail).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_EMAIL_SENDER_NAME_INVALID"));
        for (String bad : new String[] { "Shop <x@y.test>", "Shop, Inc", "me@shop", "Line\\nBreak" }) {
            save(auth, "0", "{\"enabled\":true,\"senderName\":\"" + bad + "\"" + tail).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_EMAIL_SENDER_NAME_INVALID"));
        }
        save(auth, "0", "{\"enabled\":true,\"senderName\":\"" + "x".repeat(61) + "\"" + tail)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        for (String bad : new String[] { "not-an-email", "a@b", "a b@c.test", "@c.test" }) {
            save(auth, "0", "{\"enabled\":true,\"replyTo\":\"" + bad + "\"" + tail).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_EMAIL_ADDRESS_INVALID"));
        }
        save(auth, "0", "{\"senderName\":\"Okay Name\"" + tail).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        // Nothing was stored by the failures.
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void testEmailUsesTheSenderNameAndIsThrottled() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "emailtest", "items-terms");
        String auth = owner.bearer();
        save(auth, "0", ALL_ON).andExpect(status().isOk());
        Mockito.reset(emailSender);

        test(auth, "{\"to\":\"Owner@Shop.test\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.sentTo").value("owner@shop.test"))
                .andExpect(jsonPath("$.serverConfigured").value(false));
        ArgumentCaptor<OutgoingEmail> sent = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emailSender).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("owner@shop.test");
        assertThat(sent.getValue().senderName()).isEqualTo("Green Cross Pharmacy");
        assertThat(sent.getValue().replyTo()).isEqualTo("billing@greencross.test");

        // A second one at once is refused; a bad address never reaches the sender.
        test(auth, "{\"to\":\"owner@shop.test\"}").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_EMAIL_TEST_TOO_SOON"));
        test(auth, "{\"to\":\"nope\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_EMAIL_ADDRESS_INVALID"));
        test(auth, "{\"to\":\"\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_EMAIL_ADDRESS_INVALID"));
        test(auth, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        verify(emailSender, Mockito.times(1)).send(any());
    }

    @Test
    void ownerOnlyAndAnotherTenantSeesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "emaila", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "emailb", "items-terms");
        save(a.bearer(), "0", ALL_ON).andExpect(status().isOk());

        // Another business still sees "never saved", and A's version does not apply to it.
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.senderName").doesNotExist())
                .andExpect(jsonPath("$.version").value(0));
        save(b.bearer(), "1", ALL_ON).andExpect(status().isConflict());
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> settings.allows(Kind.INVOICES))).isFalse();
        // B's test email is not held back by A's.
        test(a.bearer(), "{\"to\":\"a@shop.test\"}").andExpect(status().isOk());
        test(b.bearer(), "{\"to\":\"b@shop.test\"}").andExpect(status().isOk());

        // Who may use it: the owner only (PAGES.md: OW).
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            save(bearer, "1", ALL_ON).andExpect(status().isForbidden());
            test(bearer, "{\"to\":\"x@shop.test\"}").andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verify(emailSender, never()).send(Mockito.argThat(m -> "x@shop.test".equals(m.to())));
    }

    private ResultActions save(String auth, String version, String json) throws Exception {
        return mvc.perform(put(URL).header("Authorization", auth).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions test(String auth, String json) throws Exception {
        return mvc.perform(post(URL + "/test").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    EmailSettingService settings;

    @MockitoBean
    EmailSender emailSender;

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
