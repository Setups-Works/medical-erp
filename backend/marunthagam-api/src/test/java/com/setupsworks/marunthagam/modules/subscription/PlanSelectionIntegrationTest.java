package com.setupsworks.marunthagam.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The business choosing its own plan (/api/v1/subscription, PLT-14, onboarding Plan step) on PostgreSQL 17: the plans on
 * offer with why one can't be taken, starting a trial, switching while on a trial (dates stay), a paid plan that can't
 * be changed here, the edition and usage rules, versions, the onboarding step, audit, permissions and another
 * business. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=plan-terms",
        "meno.rate-limit.enabled=false",
        "meno.subscription.trial.days=10"
})
@AutoConfigureMockMvc
class PlanSelectionIntegrationTest {

    private static final String BASE = "/api/v1/subscription";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlanStore plans;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    Clock clock;

    @Test
    void ownerStartsATrialSwitchesPlanAndKeepsTheTrialDates() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "plansel", "plan-terms");
        UUID small = plan("SEL_S_" + shortId(), "BOTH", 5, 3, true);
        UUID big = plan("SEL_B_" + shortId(), "BOTH", 50, 10, true);
        UUID retail = plan("SEL_R_" + shortId(), "RETAIL", 5, 3, true);
        UUID off = plan("SEL_O_" + shortId(), "BOTH", 5, 3, false);
        LocalDate today = LocalDate.now(clock);

        // Nothing chosen yet: no current plan, the trial rule from configuration, and why a plan can't be taken.
        call(get(BASE), owner, null).andExpect(status().isOk()).andExpect(jsonPath("$.current").doesNotExist())
                .andExpect(jsonPath("$.trial.enabled").value(true)).andExpect(jsonPath("$.trial.days").value(10))
                .andExpect(jsonPath("$.edition").value("BOTH")).andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.usage.users").value(1)).andExpect(jsonPath("$.usage.branches").value(0))
                .andExpect(jsonPath("$.plans[?(@.id=='" + small + "')].selectable").value(true))
                .andExpect(jsonPath("$.plans[?(@.id=='" + retail + "')].selectable").value(false))
                .andExpect(jsonPath("$.plans[?(@.id=='" + retail + "')].reason").value("For Retail businesses only."))
                .andExpect(jsonPath("$.plans[?(@.id=='" + off + "')]").isEmpty());

        // Refusals leave nothing behind.
        call(post(BASE + "/trial"), owner, "{}").andExpect(status().isBadRequest());
        call(post(BASE + "/trial"), owner, plan(UUID.randomUUID())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_PLAN_NOT_FOUND"));
        call(post(BASE + "/trial"), owner, plan(retail)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_EDITION_MISMATCH"));
        call(post(BASE + "/trial"), owner, plan(off)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_PLAN_NOT_ON_SALE"));
        assertThat(count(owner, "select count(*) from tenant_subscription")).isZero();

        // Start the trial: dates from configuration, ETag = version, the onboarding step is done.
        call(post(BASE + "/trial"), owner, plan(small)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.current.trial").value(true)).andExpect(jsonPath("$.current.planId").value(small.toString()))
                .andExpect(jsonPath("$.current.startsOn").value(today.toString()))
                .andExpect(jsonPath("$.current.endsOn").value(today.plusDays(10).toString()))
                .andExpect(jsonPath("$.current.daysLeft").value(10)).andExpect(jsonPath("$.current.ended").value(false))
                .andExpect(jsonPath("$.current.maxUsers").value(5))
                .andExpect(jsonPath("$.plans[?(@.id=='" + small + "')].current").value(true));
        call(get("/api/v1/onboarding"), owner, null).andExpect(jsonPath("$.steps[?(@.code=='PLAN')].status").value("DONE"))
                .andExpect(jsonPath("$.steps[?(@.code=='PLAN')].available").value(true));

        // The same plan again changes nothing (the page may be tapped twice).
        call(post(BASE + "/trial"), owner, plan(small)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""));
        assertThat(count(owner, "select count(*) from tenant_subscription")).isEqualTo(1);

        // Switching needs the version, and keeps the trial dates (no new trial days).
        call(post(BASE + "/trial"), owner, plan(big)).andExpect(status().isPreconditionRequired());
        call(post(BASE + "/trial").header("If-Match", "\"9\""), owner, plan(big)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(post(BASE + "/trial").header("If-Match", "\"0\""), owner, plan(big)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.current.planId").value(big.toString()))
                .andExpect(jsonPath("$.current.startsOn").value(today.toString()))
                .andExpect(jsonPath("$.current.endsOn").value(today.plusDays(10).toString()))
                .andExpect(jsonPath("$.current.maxUsers").value(50));

        // create + switch
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'SUBSCRIPTION'")).isEqualTo(2);
    }

    @Test
    void aPlanBelowTheBusinessUsageIsRefusedAndAPaidPlanCannotBeChanged() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "planuse", "plan-terms");
        staff(owner, "BILLING_OPERATOR");
        staff(owner, "PHARMACIST");
        UUID tiny = plan("USE_T_" + shortId(), "BOTH", 2, null, true);
        UUID roomy = plan("USE_R_" + shortId(), "BOTH", 3, null, true);

        call(get(BASE), owner, null).andExpect(jsonPath("$.usage.users").value(3))
                .andExpect(jsonPath("$.plans[?(@.id=='" + tiny + "')].selectable").value(false))
                .andExpect(jsonPath("$.plans[?(@.id=='" + tiny + "')].reason").value("Your business has 3 active users; this plan allows 2."));
        call(post(BASE + "/trial"), owner, plan(tiny)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_USAGE_OVER_LIMIT"));
        call(post(BASE + "/trial"), owner, plan(roomy)).andExpect(status().isOk())
                // The bars: users are at the limit (3 of 3); no limit on branches; devices and invoices only warn.
                .andExpect(jsonPath("$.meters[?(@.key=='USERS')].level").value("REACHED"))
                .andExpect(jsonPath("$.meters[?(@.key=='USERS')].enforced").value(true))
                .andExpect(jsonPath("$.meters[?(@.key=='BRANCHES')].level").value("OK"))
                .andExpect(jsonPath("$.meters[?(@.key=='INVOICES')].enforced").value(false))
                .andExpect(jsonPath("$.usage.devices").value(0)).andExpect(jsonPath("$.usage.invoicesThisMonth").value(0));

        // Staff (or a license key) move the business to a paid plan: it can't be switched here any more.
        TenantContext.callAsSystem(() -> jdbc.update("update tenant_subscription set is_trial = false where tenant_id = ?", owner.tenantId()));
        call(post(BASE + "/trial").header("If-Match", "\"0\""), owner, plan(tiny)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_ALREADY_ACTIVE"));
        call(get(BASE), owner, null).andExpect(jsonPath("$.current.trial").value(false))
                .andExpect(jsonPath("$.plans[?(@.id=='" + tiny + "')].selectable").value(false))
                .andExpect(jsonPath("$.plans[?(@.id=='" + tiny + "')].reason").value("Your business already has a plan. Contact Marunthagam to change it."));
    }

    @Test
    void onlyTheOwnerAndNobodyElsesBusinessIsTouched() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "plan-a", "plan-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "plan-b", "plan-terms");
        UUID shared = plan("TEN_S_" + shortId(), "BOTH", 5, 3, true);
        call(post(BASE + "/trial"), a, plan(shared)).andExpect(status().isOk());

        // B sees no plan of A's and starting its own trial leaves A's subscription alone.
        call(get(BASE), b, null).andExpect(jsonPath("$.current").doesNotExist());
        call(post(BASE + "/trial"), b, plan(shared)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""));
        assertThat(count(a, "select count(*) from tenant_subscription")).isEqualTo(1);
        assertThat(count(b, "select count(*) from tenant_subscription")).isEqualTo(1);
        // A tenant id in the body is ignored: the business is the token's.
        call(post(BASE + "/trial"), a, "{\"planId\":\"" + shared + "\",\"tenantId\":\"" + b.tenantId() + "\"}").andExpect(status().isOk());

        // No token, and a role without the permission.
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        String cashier = staff(a, "BILLING_OPERATOR");
        mvc.perform(get(BASE).header("Authorization", cashier)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(post(BASE + "/trial").contentType(MediaType.APPLICATION_JSON).content(plan(shared)).header("Authorization", cashier))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ helpers

    private static String plan(UUID id) {
        return "{\"planId\":\"" + id + "\"}";
    }

    private UUID plan(String code, String edition, Integer users, Integer branches, boolean active) {
        UUID id = UUID.randomUUID();
        TenantContext.callAsSystem(() -> plans.insert(new PlanRow(id, code, "Plan " + code, edition, users, branches, null, null,
                List.of(), 12, 15, new BigDecimal("1499"), "INR", active, LocalDate.of(2020, 1, 1), null, 0), null, Instant.now()));
        return id;
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", who.bearer()));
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

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(java.util.Locale.ROOT);
    }
}
