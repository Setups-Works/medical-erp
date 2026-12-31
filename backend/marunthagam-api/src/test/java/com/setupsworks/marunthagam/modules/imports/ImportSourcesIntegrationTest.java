package com.setupsworks.marunthagam.modules.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Files exported from other pharmacy software (PLT-26, /admin/imports and /onboarding/data): the feature is off per
 * business until the setting is on, a known source's column names are read, a wrong or unknown source is refused, the
 * source stays on a re-run, and another business neither sees the source nor the setting. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ImportSourcesIntegrationTest {

    private static final String URL = "/api/v1/imports";
    /** Headers a Marg export might have: none of them is one of our own column names. */
    private static final String MARG_ITEMS = String.join("\n", "Item Name,Company,Salt Name,HSN",
            "Para 500 Tablet,Acme Pharma,Paracetamol,3004");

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
    void aSourceNeedsTheSettingAndThenItsHeadersAreRead() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impsrca", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "impsrcb", "items-terms");

        // Off by default: nothing listed, and a source is refused.
        call(get(URL + "/sources"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.items").isEmpty());
        upload(owner, "items", "marg.csv", MARG_ITEMS, "marg").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORTS_SOURCE_OFF"));
        // Without a source the same file is not ours: the name column is missing.
        upload(owner, "items", "plain.csv", MARG_ITEMS, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORTS_COLUMNS_MISSING"));

        switchOn(owner);
        call(get(URL + "/sources"), owner).andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.items.length()").value(5)).andExpect(jsonPath("$.items[0].code").value("marg"))
                .andExpect(jsonPath("$.items[0].label").value("Marg ERP"));
        // Another business is not switched on by this one.
        call(get(URL + "/sources"), other).andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.items").isEmpty());
        upload(other, "items", "marg.csv", MARG_ITEMS, "marg").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORTS_SOURCE_OFF"));

        upload(owner, "items", "marg.csv", MARG_ITEMS, "nosuchsoftware").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMPORTS_SOURCE_UNKNOWN"));
        upload(owner, "items", "marg.csv", MARG_ITEMS, "Bad Code!").andExpect(status().isBadRequest());

        String res = upload(owner, "items", "marg.csv", MARG_ITEMS, "marg").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.source").value("marg")).andReturn().getResponse().getContentAsString();
        UUID job = UUID.fromString(JsonPath.read(res, "$.id"));
        awaitStatus(owner, job, "VALIDATED");
        // The row is read through the aliases (the manufacturer is not in the master yet, so it is the one error).
        call(get(URL + "/" + job + "/rows"), owner).andExpect(jsonPath("$.items[0].values.name").value("Para 500 Tablet"))
                .andExpect(jsonPath("$.items[0].values.genericName").value("Paracetamol"))
                .andExpect(jsonPath("$.items[0].values.hsnCode").value("3004"));

        // A re-run keeps the source.
        String again = call(post(URL + "/" + job + "/rerun"), owner).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.source").value("marg")).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(again, "$.rerunOf")).isEqualTo(job.toString());
        // Another business cannot see the job.
        call(get(URL + "/" + job), other).andExpect(status().isNotFound());
    }

    @Test
    void aSourceNeedsTheImportPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "impsrcp", "items-terms");
        switchOn(owner);
        String cashier = staffBearer(owner, "BILLING_OPERATOR");
        mvc.perform(get(URL + "/sources").header("Authorization", cashier)).andExpect(status().isForbidden());
        mvc.perform(multipart(URL).file(new MockMultipartFile("file", "m.csv", "text/csv",
                MARG_ITEMS.getBytes(StandardCharsets.UTF_8))).param("type", "items").param("source", "marg")
                .header("Authorization", cashier)).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions upload(SignedUp who, String type, String name, String csv, String source) throws Exception {
        var req = multipart(URL).file(new MockMultipartFile("file", name, "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                .param("type", type);
        if (source != null) {
            req.param("source", source);
        }
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void awaitStatus(SignedUp who, UUID job, String wanted) throws Exception {
        String last = null;
        long deadline = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < deadline) {
            String body = call(get(URL + "/" + job), who).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            last = JsonPath.read(body, "$.status");
            if (wanted.equals(last)) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Job " + job + " is " + last + ", expected " + wanted);
    }

    private void switchOn(SignedUp who) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'imports.sources_enabled', 'true', now())
                on conflict (tenant_id, key) do update set value = 'true'""", who.tenantId()));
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
