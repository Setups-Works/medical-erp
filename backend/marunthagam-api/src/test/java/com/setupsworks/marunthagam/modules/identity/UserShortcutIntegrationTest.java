package com.setupsworks.marunthagam.modules.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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

/** My keyboard shortcuts (/api/v1/me/shortcuts, MKT-08): each person's own keys, shape checks, one key one action. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class UserShortcutIntegrationTest {

    private static final String URL = "/api/v1/me/shortcuts";

    @Test
    void eachPersonKeepsTheirOwnKeys() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "keysa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "keysb", "items-terms");
        call(get(URL), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());

        call(put(URL + "/grid.save-post-confirm"), a.bearer(), "{\"keys\":\"Ctrl+Alt+S\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.keys").value("Ctrl+Alt+S"));
        call(put(URL + "/grid.save-post-confirm"), a.bearer(), "{\"keys\":\"F7\"}").andExpect(status().isOk());
        call(put(URL + "/grid.new-line"), a.bearer(), "{\"keys\":\"F7\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDENTITY_SHORTCUT_KEYS_TAKEN"));
        for (String bad : new String[] { "S", "Ctrl", "Shift+S", "F13", "Ctrl+Alt+Shift+Ctrl+S", "Ctrl+ab", " " }) {
            call(put(URL + "/grid.new-line"), a.bearer(), "{\"keys\":\"" + bad + "\"}").andExpect(status().isBadRequest());
        }
        call(put(URL + "/Not A Shortcut"), a.bearer(), "{\"keys\":\"F8\"}").andExpect(status().is4xxClientError());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].shortcutId").value("grid.save-post-confirm"))
                .andExpect(jsonPath("$.items[0].keys").value("F7"));

        // Another business, and another person in the same business, see none of it and can reuse the key.
        call(get(URL), b.bearer(), null).andExpect(jsonPath("$.items").isEmpty());
        call(put(URL + "/grid.new-line"), b.bearer(), "{\"keys\":\"F7\"}").andExpect(status().isOk());
        String colleague = staffBearer(a, "BILLING_OPERATOR");
        call(get(URL), colleague, null).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        call(delete(URL + "/grid.save-post-confirm"), a.bearer(), null).andExpect(status().isNoContent());
        call(delete(URL + "/grid.save-post-confirm"), a.bearer(), null).andExpect(status().isNoContent());
        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.items").isEmpty());
        call(put(URL + "/grid.item-search-barcode"), b.bearer(), "{\"keys\":\"F6\"}").andExpect(status().isOk());
        call(delete(URL), b.bearer(), null).andExpect(status().isNoContent());
        call(get(URL), b.bearer(), null).andExpect(jsonPath("$.items").isEmpty());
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
