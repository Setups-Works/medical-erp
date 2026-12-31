package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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

/** Staff training (/api/v1/training, ADM-13) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class TrainingIntegrationTest {

    private static final String URL = "/api/v1/training";
    private static final String QUIZ = "/api/v1/training/lessons/{code}/attempts";
    private static final String CERTIFICATE = "/api/v1/training/certificate";
    private static final String STAFF = "/api/v1/training/staff";

    /** V202612320300: texts seeded under the product's earlier name; codes and license keys keep it. */
    @Test
    void seededTextsSayTheProductsName() {
        List<String> old = TenantContext.callAsSystem(() -> jdbc.queryForList("""
                select t from (
                    select description as t from permission union all select label from platform_permission
                    union all select label from lookup_option union all select description from alert_rule_type
                    union all select subject || body from onboarding_nudge_template union all select body from ai_notice
                    union all select description from api_scope union all select summary from api_scope_endpoint
                    union all select title || summary || array_to_string(steps, ' ') from training_lesson
                    union all select question || explanation || array_to_string(options, ' ') from training_question) x
                 where t ~ 'MENO'""", String.class));
        assertThat(old).isEmpty();
    }

    @Test
    void lessonsFollowPermissionsAndTheCertificateNeedsThemAll() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "traina", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "trainb", "items-terms");
        String cashier = staffBearer(a, "BILLING_OPERATOR");

        String mine = call(get(URL), cashier, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.lessons[0].code").value("GETTING_STARTED"))
                .andExpect(jsonPath("$.lessons[?(@.code == 'COUNTER_BILLING')]").exists())
                .andExpect(jsonPath("$.lessons[?(@.code == 'PEOPLE_AND_ACCESS')]").doesNotExist())
                .andExpect(jsonPath("$.lessons[0].questions[0].answer").doesNotExist())
                .andExpect(jsonPath("$.lessons[0].questions[0].explanation").doesNotExist())
                .andExpect(jsonPath("$.canGetCertificate").value(false)).andReturn().getResponse().getContentAsString();
        call(post(CERTIFICATE), cashier, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDENTITY_TRAINING_NOT_FINISHED"));

        // Wrong answers fail, incomplete ones are refused, a lesson of another job isn't found.
        call(post(QUIZ, "GETTING_STARTED"), cashier, "{\"version\":1,\"answers\":[1,2,2]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(false)).andExpect(jsonPath("$.score").value(0))
                .andExpect(jsonPath("$.marks[0].answer").value(2));
        call(post(QUIZ, "GETTING_STARTED"), cashier, "{\"version\":1,\"answers\":[1]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDENTITY_LESSON_ANSWERS_INVALID"));
        call(post(QUIZ, "GETTING_STARTED"), cashier, "{\"version\":1,\"answers\":[1,9,1]}").andExpect(status().isBadRequest());
        call(post(QUIZ, "GETTING_STARTED"), cashier, "{\"version\":2,\"answers\":[2,1,1]}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDENTITY_LESSON_CHANGED"));
        call(post(QUIZ, "PEOPLE_AND_ACCESS"), cashier, "{\"version\":1,\"answers\":[2,1,3]}").andExpect(status().isNotFound());

        List<String> codes = JsonPath.read(mine, "$.lessons[*].code");
        for (String code : codes) {
            List<Integer> right = jdbc.queryForList("select answer from training_question where lesson_code = ? order by question_no", Integer.class, code);
            call(post(QUIZ, code), cashier, "{\"version\":1,\"answers\":" + right + "}").andExpect(status().isOk()).andExpect(jsonPath("$.passed").value(true));
        }
        call(get(URL), cashier, null).andExpect(jsonPath("$.passed").value(codes.size())).andExpect(jsonPath("$.canGetCertificate").value(true));
        call(post(CERTIFICATE), cashier, null).andExpect(status().isOk()).andExpect(jsonPath("$.number").value("TRN-0001"))
                .andExpect(jsonPath("$.personName").value("Staff")).andExpect(jsonPath("$.lessons.length()").value(codes.size()));
        call(post(CERTIFICATE), cashier, null).andExpect(status().isOk()).andExpect(jsonPath("$.number").value("TRN-0001"));

        // The owner sees the cashier's progress; the cashier may not; the other business sees only its own people.
        call(get(STAFF), a.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.name == 'Staff')].certificateNumber").value("TRN-0001"))
                .andExpect(jsonPath("$.items[?(@.name == 'Staff')].certificateCurrent").value(true));
        call(get(STAFF), cashier, null).andExpect(status().isForbidden());
        call(get(STAFF), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.name == 'Staff')]").isEmpty());
        call(get(URL), b.bearer(), null).andExpect(jsonPath("$.passed").value(0)).andExpect(jsonPath("$.certificate").doesNotExist());
        Integer seen = TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForObject("select count(*) from training_attempt where tenant_id = ?", Integer.class, b.tenantId()));
        assertThat(seen).isZero();
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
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

    @MockitoBean
    EmailSender emailSender;
}
