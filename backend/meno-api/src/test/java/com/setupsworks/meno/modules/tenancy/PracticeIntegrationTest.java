package com.setupsworks.meno.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.identity.domain.AppUser;
import com.setupsworks.meno.modules.identity.repository.AppUserRepository;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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
 * Practice mode (/api/v1/onboarding/practice, AUT-12) on PostgreSQL 17: lifecycle start, blocked step, end, start again,
 * the onboarding step, audit, permissions, cross-tenant isolation and the database constraints. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=practice-terms"
})
@AutoConfigureMockMvc
class PracticeIntegrationTest {

    private static final String URL = "/api/v1/onboarding/practice";
    private static final String AUDIT = "select count(*) from audit_log where entity_type = 'PRACTICE_SESSION'";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void lifecycleStartBlockedEndStartAgain() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pracowner", "practice-terms");

        // Before anything: not started, the four tour steps in order, none available, none done.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NOT_STARTED"))
                .andExpect(jsonPath("$.session").doesNotExist()).andExpect(jsonPath("$.steps.length()").value(4))
                .andExpect(jsonPath("$.steps[0].code").value("PURCHASE")).andExpect(jsonPath("$.steps[0].sortOrder").value(1))
                .andExpect(jsonPath("$.steps[0].title").value("Make a purchase"))
                .andExpect(jsonPath("$.steps[0].needsFeature").value("purchase"))
                .andExpect(jsonPath("$.steps[1].code").value("BILL"))
                .andExpect(jsonPath("$.steps[2].code").value("RETURN"))
                .andExpect(jsonPath("$.steps[3].code").value("DAY_BOOK"))
                .andExpect(jsonPath("$.steps[?(@.available == true)]").isEmpty())
                .andExpect(jsonPath("$.steps[?(@.completed == true)]").isEmpty());

        // Nothing to complete or end before starting.
        call(post(URL + "/end"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRACTICE_NOT_ACTIVE"));
        call(post(URL + "/steps/BILL/complete"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRACTICE_NOT_ACTIVE"));

        // Start: 201, active, started by the signed-in person (named); a second start is a conflict.
        String first = call(post(URL + "/start"), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.session.id").isNotEmpty())
                .andExpect(jsonPath("$.session.endedAt").doesNotExist()).andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.session.id");
        call(post(URL + "/start"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRACTICE_ALREADY_ACTIVE"));

        // A step whose module isn't built stays blocked; an unknown or oddly shaped code is 404 / 400.
        call(post(URL + "/steps/BILL/complete"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRACTICE_STEP_NOT_AVAILABLE"));
        call(post(URL + "/steps/NOPE/complete"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRACTICE_STEP_UNKNOWN"));
        call(post(URL + "/steps/bad-code/complete"), owner).andExpect(status().isBadRequest());
        assertThat(count(owner, "select count(*) from practice_progress")).isZero();

        // End: ended, the onboarding step PRACTICE is done; ending again is a conflict; GET shows the ended session.
        call(post(URL + "/end"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ENDED"))
                .andExpect(jsonPath("$.session.id").value(firstId)).andExpect(jsonPath("$.session.endedAt").isNotEmpty());
        call(post(URL + "/end"), owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRACTICE_NOT_ACTIVE"));
        call(get(URL), owner).andExpect(jsonPath("$.status").value("ENDED"));
        call(get("/api/v1/onboarding"), owner).andExpect(jsonPath("$.steps[?(@.code == 'PRACTICE')].status").value("DONE"))
                .andExpect(jsonPath("$.steps[?(@.code == 'PRACTICE')].available").value(true));

        // Start again: a new session; the first one stays as history.
        String second = call(post(URL + "/start"), owner).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(second, "$.session.id")).isNotEqualTo(firstId);
        assertThat(count(owner, "select count(*) from practice_session")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from practice_session where status = 'ACTIVE'")).isEqualTo(1);

        // Audit: start, end, start. No sample data anywhere: only the session rows exist.
        assertThat(count(owner, AUDIT)).isEqualTo(3);
    }

    @Test
    void anAvailableStepCanBeCompletedOnceAnyOrder() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pracsteps", "practice-terms");
        // Pretend the day book shipped (a later migration flips this for real); restored afterwards.
        jdbc.update("update practice_tour_step set available = true where code = 'DAY_BOOK'");
        try {
            call(post(URL + "/start"), owner).andExpect(status().isCreated());
            call(post(URL + "/steps/DAY_BOOK/complete"), owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$.steps[?(@.code == 'DAY_BOOK')].completed").value(true))
                    .andExpect(jsonPath("$.steps[?(@.code == 'DAY_BOOK')].completedAt").isNotEmpty())
                    .andExpect(jsonPath("$.steps[?(@.code == 'BILL')].completed").value(false));
            // Done twice = same result, one row, one audit entry (start + complete).
            call(post(URL + "/steps/DAY_BOOK/complete"), owner).andExpect(status().isOk());
            assertThat(count(owner, "select count(*) from practice_progress")).isEqualTo(1);
            assertThat(count(owner, AUDIT)).isEqualTo(2);
        } finally {
            jdbc.update("update practice_tour_step set available = false where code = 'DAY_BOOK'");
        }
    }

    @Test
    void theDatabaseHoldsTheRulesToo() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pracdb", "practice-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pracdb2", "practice-terms");
        String insert = """
                insert into practice_session (id, tenant_id, status, started_at, ended_at, created_at, updated_at)
                values (?, ?, ?, now(), %s, now(), now())""";
        // Unknown status, ended without an end time, active with one.
        for (Object[] row : new Object[][] {{"GONE", "null"}, {"ENDED", "null"}, {"ACTIVE", "now()"}}) {
            assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                    () -> jdbc.update(insert.formatted(row[1]), Uuids.v7(), a.tenantId(), row[0])))
                    .as(String.valueOf(row[0])).isInstanceOf(Exception.class);
        }
        UUID id = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update(insert.formatted("null"), id, a.tenantId(), "ACTIVE"));
        // A second ACTIVE session for the same tenant is refused; another tenant may have its own.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update(insert.formatted("null"), Uuids.v7(), a.tenantId(), "ACTIVE")))
                .isInstanceOf(Exception.class);
        TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.update(insert.formatted("null"), Uuids.v7(), b.tenantId(), "ACTIVE"));
        // Progress can't name another tenant's session or an unknown step.
        String progress = "insert into practice_progress (session_id, step_code, tenant_id, completed_at) values (?, ?, ?, now())";
        assertThatThrownBy(() -> TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.update(progress, id, "BILL", b.tenantId()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update(progress, id, "NOPE", a.tenantId()))).isInstanceOf(Exception.class);
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "practa", "practice-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "practb", "practice-terms");
        call(post(URL + "/start"), a).andExpect(status().isCreated());

        // Another business sees none of it, and its own state is independent (RLS: only its own rows).
        call(get(URL), b).andExpect(jsonPath("$.status").value("NOT_STARTED")).andExpect(jsonPath("$.session").doesNotExist());
        call(post(URL + "/end"), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRACTICE_NOT_ACTIVE"));
        call(post(URL + "/start"), b).andExpect(status().isCreated());
        assertThat(count(b, "select count(*) from practice_session")).isEqualTo(1);
        call(get(URL), a).andExpect(jsonPath("$.status").value("ACTIVE"));

        // A billing operator and a pharmacist may look but not change; a branch manager may do both.
        for (String role : new String[] {"BILLING_OPERATOR", "PHARMACIST"}) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
            mvc.perform(post(URL + "/start").header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(post(URL + "/end").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL + "/steps/BILL/complete").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        String manager = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(post(URL + "/end").header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENDED"));

        // Someone without any practice permission (an accountant) is denied the read too.
        String none = staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(URL).header("Authorization", none)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(get(URL), null).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(who == null ? req : req.header("Authorization", who.bearer()));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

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
