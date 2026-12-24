package com.setupsworks.marunthagam.modules.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** PLT-08 on PostgreSQL: sign in with email or mobile, mobile unique per user, logout from all devices. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=login-terms",
        "meno.identity.max-failed-attempts=5"
})
@AutoConfigureMockMvc
class LoginAndLogoutAllIntegrationTest {

    private static final String PASSWORD = "tenant-pass-123";

    @Autowired
    MockMvc mvc;

    @Test
    void signsInWithEmailOrMobileInAnyCommonForm() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "login", "login-terms");
        String m = owner.mobile();
        for (String identifier : new String[] {
                owner.email().toUpperCase(), m, "+91" + m, "91" + m, "+91 " + m.substring(0, 5) + " " + m.substring(5),
                m.substring(0, 5) + "-" + m.substring(5)}) {
            login(identifier, PASSWORD).andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.id").value(owner.userId().toString()));
        }
    }

    @Test
    void unknownOrMalformedIdentifierLooksLikeAWrongPassword() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "wrong", "login-terms");
        for (String identifier : new String[] {"5876543210", "12345", "not-an-email", CrossTenantSupport.uniqueMobile()}) {
            login(identifier, PASSWORD).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
        }
        login(owner.mobile(), "wrong-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    }

    @Test
    void secondSignUpWithTheSameMobileIsRefused() throws Exception {
        SignedUp first = CrossTenantSupport.signUp(mvc, "first", "login-terms");
        String body = """
                {"ownerName":"Second Owner","mobile":"%s","email":"second-%s","password":"tenant-pass-123",
                 "businessName":"Second Medicals","stateCode":"33","startWith":"TRIAL",
                 "acceptedTermsVersion":"login-terms"}""".formatted(first.mobile(), first.email());
        mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDENTITY_MOBILE_TAKEN"));
    }

    @Test
    void logoutAllEndsEverySessionOfThatUserOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "devices", "login-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "other", "login-terms");
        Cookie laptop = refreshCookie(login(owner.email(), PASSWORD));
        Cookie counterPc = refreshCookie(login(owner.mobile(), PASSWORD));
        Cookie otherTenant = refreshCookie(login(other.email(), PASSWORD));

        mvc.perform(post("/api/v1/auth/logout-all").header("Authorization", owner.bearer()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("meno_refresh", 0));

        mvc.perform(post("/api/v1/auth/refresh").cookie(laptop)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(counterPc)).andExpect(status().isUnauthorized());
        // Another tenant's user keeps their session.
        mvc.perform(post("/api/v1/auth/refresh").cookie(otherTenant)).andExpect(status().isOk());
        // Signing in again still works.
        login(owner.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void signInsAtTheSameMomentAllSucceedAndWrongPasswordsAllCount() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "atonce", "login-terms");
        assertThat(together(6, owner.email(), PASSWORD)).containsOnly(200);

        assertThat(together(5, owner.email(), "wrong-password")).containsOnly(401);
        login(owner.email(), PASSWORD).andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("AUTH_LOCKED"));
    }

    private List<Integer> together(int times, String identifier, String password) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(times)) {
            List<Future<Integer>> answers = new ArrayList<>();
            for (int i = 0; i < times; i++) {
                answers.add(pool.submit(() -> {
                    go.await();
                    return login(identifier, password).andReturn().getResponse().getStatus();
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> a : answers) {
                statuses.add(a.get());
            }
            return statuses;
        }
    }

    @Test
    void logoutAllNeedsASignedInUser() throws Exception {
        mvc.perform(post("/api/v1/auth/logout-all")).andExpect(status().isUnauthorized());
    }

    private ResultActions login(String identifier, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"" + identifier + "\",\"password\":\"" + password + "\"}"));
    }

    private static Cookie refreshCookie(ResultActions login) throws Exception {
        return login.andExpect(status().isOk()).andReturn().getResponse().getCookie("meno_refresh");
    }
}
