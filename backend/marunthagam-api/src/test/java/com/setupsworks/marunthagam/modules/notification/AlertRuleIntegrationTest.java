package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
 * Alert rules (NTF-05) on PostgreSQL 17: defaults until a business saves a rule, thresholds checked against each
 * rule's range, optimistic locking, who may read and change them, and no leakage between businesses.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class AlertRuleIntegrationTest {

    private static final String URL = "/api/v1/alert-rules";

    @Test
    void ownerSeesDefaultsThenChangesARule() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ruleowner", "items-terms");
        mvc.perform(get(URL).header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.rules.length()").value(8))
                .andExpect(jsonPath("$.rules[0].code").value("LOW_STOCK"))
                .andExpect(jsonPath("$.rules[0].thresholdUnit").doesNotExist())
                .andExpect(jsonPath("$.rules[1].code").value("NEAR_EXPIRY"))
                .andExpect(jsonPath("$.rules[1].thresholdUnit").value("DAYS"))
                .andExpect(jsonPath("$.rules[1].threshold").value(90))
                .andExpect(jsonPath("$.rules[1].customised").value(false))
                .andExpect(jsonPath("$.rules[1].version").value(0))
                .andExpect(jsonPath("$.rules[4].code").value("DEVICE_NOT_SYNCED"))
                .andExpect(jsonPath("$.rules[4].thresholdUnit").value("HOURS"));

        // Same as the default: nothing stored, version stays 0.
        mvc.perform(put(URL + "/NEAR_EXPIRY").header("Authorization", owner.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":90}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.customised").value(false))
                .andExpect(jsonPath("$.version").value(0));

        mvc.perform(put(URL + "/NEAR_EXPIRY").header("Authorization", owner.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":60}"))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.threshold").value(60)).andExpect(jsonPath("$.customised").value(true));
    }

    @Test
    void thresholdsAreCheckedAndSavesAreVersioned() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rulechk", "items-terms");
        String auth = owner.bearer();
        // Range, missing and not-allowed thresholds.
        save(auth, "NEAR_EXPIRY", "0", "{\"enabled\":true,\"threshold\":0}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_RULE_THRESHOLD_RANGE"));
        save(auth, "NEAR_EXPIRY", "0", "{\"enabled\":true,\"threshold\":366}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_RULE_THRESHOLD_RANGE"));
        save(auth, "DEVICE_NOT_SYNCED", "0", "{\"enabled\":true}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_RULE_THRESHOLD_REQUIRED"));
        save(auth, "LOW_STOCK", "0", "{\"enabled\":true,\"threshold\":5}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_RULE_THRESHOLD_NOT_ALLOWED"));
        save(auth, "LOW_STOCK", "0", "{\"threshold\":null}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        save(auth, "NOPE", "0", "{\"enabled\":true}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_RULE_UNKNOWN"));
        mvc.perform(put(URL + "/LOW_STOCK").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isPreconditionRequired());

        // First save stores version 1 ("never saved" is 0); a stale 0 is then a conflict; the next save moves on.
        save(auth, "LOW_STOCK", "0", "{\"enabled\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.customised").value(true))
                .andExpect(jsonPath("$.version").value(1));
        save(auth, "LOW_STOCK", "0", "{\"enabled\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        save(auth, "LOW_STOCK", "1", "{\"enabled\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.version").value(2));
        // The same values again change nothing.
        save(auth, "LOW_STOCK", "2", "{\"enabled\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
        mvc.perform(get(URL).header("Authorization", auth)).andExpect(jsonPath("$.rules[0].version").value(2))
                .andExpect(jsonPath("$.rules[0].enabled").value(true));
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rulea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ruleb", "items-terms");
        save(a.bearer(), "CREDIT_OVERDUE", "0", "{\"enabled\":false,\"threshold\":10}").andExpect(status().isOk());

        // Another business still sees Marunthagam's defaults, not A's choice.
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.rules[2].code").value("CREDIT_OVERDUE"))
                .andExpect(jsonPath("$.rules[2].enabled").value(true)).andExpect(jsonPath("$.rules[2].threshold").value(1))
                .andExpect(jsonPath("$.rules[2].customised").value(false));
        // And a stale version from A's save does not apply to B's rule.
        save(b.bearer(), "CREDIT_OVERDUE", "1", "{\"enabled\":false,\"threshold\":10}")
                .andExpect(status().isConflict());
        save(b.bearer(), "CREDIT_OVERDUE", "0", "{\"enabled\":false,\"threshold\":10}").andExpect(status().isOk());

        // Who may use it: OW BM. Not the pharmacist, the billing operator or the accountant.
        String manager = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(get(URL).header("Authorization", manager)).andExpect(status().isOk());
        save(manager, "LOW_STOCK", "0", "{\"enabled\":false}").andExpect(status().isOk());
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            save(bearer, "LOW_STOCK", "0", "{\"enabled\":true}").andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions save(String auth, String code, String version, String json)
            throws Exception {
        return mvc.perform(put(URL + "/" + code).header("Authorization", auth).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(json));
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
