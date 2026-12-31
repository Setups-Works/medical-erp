package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Notification centre (NTF-01) on PostgreSQL 17: a person sees and changes only their own notifications, never
 * another person's in the same business and never another business's. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class NotificationCentreIntegrationTest {

    private static final String URL = "/api/v1/notifications";


    private UUID notify(SignedUp who, UUID userId, String kind, String title) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> notifier.notify(userId,
                new Notice(kind, Severity.WARNING, title, "Body of " + title, "/inventory/stock")));
    }

    @Test
    void ownerSeesAndReadsOwnNotifications() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ntfowner", "items-terms");
        UUID first = notify(owner, owner.userId(), "LOW_STOCK", "Paracetamol is low");
        notify(owner, owner.userId(), "NEAR_EXPIRY", "A batch expires soon");

        mvc.perform(get(URL + "/unread-count").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        mvc.perform(get(URL).header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("A batch expires soon"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[1].kind").value("LOW_STOCK"))
                .andExpect(jsonPath("$.items[1].severity").value("WARNING"))
                .andExpect(jsonPath("$.items[1].link").value("/inventory/stock"))
                .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.unreadCount").value(2));

        mvc.perform(post(URL + "/" + first + "/read").header("Authorization", owner.bearer()))
                .andExpect(status().isNoContent());
        // Marking again is fine and changes nothing.
        mvc.perform(post(URL + "/" + first + "/read").header("Authorization", owner.bearer()))
                .andExpect(status().isNoContent());
        mvc.perform(get(URL).param("unread", "true").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("NEAR_EXPIRY"))
                .andExpect(jsonPath("$.unreadCount").value(1));

        mvc.perform(post(URL + "/read-all").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));
        mvc.perform(get(URL + "/unread-count").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.count").value(0));
        mvc.perform(get(URL).param("size", "1").param("page", "1").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get(URL).param("size", "0").header("Authorization", owner.bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void nobodyElseCanSeeOrChangeMyNotifications() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ntfa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ntfb", "items-terms");
        UUID mine = notify(a, a.userId(), "LOW_STOCK", "Only for the owner of A");

        // Another business: empty inbox, and the id is simply not found.
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.unreadCount").value(0));
        mvc.perform(post(URL + "/" + mine + "/read").header("Authorization", b.bearer()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
        mvc.perform(post(URL + "/read-all").header("Authorization", b.bearer())).andExpect(jsonPath("$.updated").value(0));

        // Another person in the same business: also empty and not found.
        String colleague = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(get(URL).header("Authorization", colleague)).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(post(URL + "/" + mine + "/read").header("Authorization", colleague))
                .andExpect(status().isNotFound());
        mvc.perform(post(URL + "/read-all").header("Authorization", colleague))
                .andExpect(jsonPath("$.updated").value(0));

        // It is still unread for its owner.
        mvc.perform(get(URL + "/unread-count").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void noticesAreCheckedAndStayInsideTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ntfchk", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ntfchkb", "items-terms");
        Notice fine = new Notice("LOW_STOCK", Severity.INFO, "Title", null, null);

        // A person of another business can't be notified from this one.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> notifier.notify(b.userId(), fine)))
                .isInstanceOf(IllegalArgumentException.class);
        for (Notice bad : new Notice[] {
                new Notice("low", Severity.INFO, "T", null, null),
                new Notice("LOW_STOCK", Severity.INFO, " T", null, null),
                new Notice("LOW_STOCK", Severity.INFO, "", null, null),
                new Notice("LOW_STOCK", Severity.INFO, "x".repeat(121), null, null),
                new Notice("LOW_STOCK", Severity.INFO, "T", "x".repeat(501), null),
                new Notice("LOW_STOCK", Severity.INFO, "T", null, "https://elsewhere.test"),
                new Notice("LOW_STOCK", null, "T", null, null) }) {
            assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(), () -> notifier.notify(a.userId(), bad)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> notifier.notify(a.userId(), fine))).isNotNull();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    InAppNotifier notifier;

    @MockitoBean
    EmailSender emailSender;

    private String staffBearer(SignedUp owner, String role) throws Exception {
        return "Bearer " + login(owner, staff(owner, role));
    }

    private String staff(SignedUp owner, String role) {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        return email;
    }

    private String login(SignedUp owner, String email) throws Exception {
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.accessToken");
    }
}
