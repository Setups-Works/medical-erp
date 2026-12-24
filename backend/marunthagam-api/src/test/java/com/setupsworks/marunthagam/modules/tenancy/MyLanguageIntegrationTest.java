package com.setupsworks.marunthagam.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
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

/** Each person's own screen language (/api/v1/me/language, PLT-18) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class MyLanguageIntegrationTest {

    private static final String URL = "/api/v1/me/language";

    @Test
    void eachPersonHasTheirOwnLanguageAndFollowsTheBusinessOtherwise() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "langa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "langb", "items-terms");
        String colleague = staffBearer(a, "BILLING_OPERATOR");
        call(get(URL), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.language").value("EN")).andExpect(jsonPath("$.own").doesNotExist())
                .andExpect(jsonPath("$.choices.length()").value(3));

        call(put(URL), colleague, "{\"language\":\"TA\"}").andExpect(status().isOk()).andExpect(jsonPath("$.language").value("TA")).andExpect(jsonPath("$.business").value("EN"));
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.language").value("EN"));
        call(get(URL), b.bearer(), null).andExpect(jsonPath("$.language").value("EN"));

        // The business moves to Hindi: people without a choice follow, the colleague keeps Tamil, the other business sees nothing.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("update tenant set language = 'HI' where id = ?", a.tenantId()));
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.language").value("HI"));
        call(get(URL), colleague, null).andExpect(jsonPath("$.language").value("TA"));
        call(get(URL), b.bearer(), null).andExpect(jsonPath("$.language").value("EN"));
        call(put(URL), colleague, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.language").value("HI")).andExpect(jsonPath("$.own").doesNotExist());

        call(put(URL), a.bearer(), "{\"language\":\"XX\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_OPTION_INVALID"));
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
