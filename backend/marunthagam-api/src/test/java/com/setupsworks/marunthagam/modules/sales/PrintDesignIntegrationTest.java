package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Print designer (DOC-05) on PostgreSQL 17: defaults, every rule, first save and If-Match, logo kinds, reset, permissions, audit and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=pd-terms"
})
@AutoConfigureMockMvc
class PrintDesignIntegrationTest {

    private static final String URL = "/api/v1/print-designs";
    private static final String DOC = "/SALES_INVOICE";
    private static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private ResultActions upload(org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private static String body(String fields, String terms, int copies, String labels) {
        return "{\"fields\":%s,\"terms\":%s,\"copies\":%d,\"copyLabels\":%s}".formatted(fields, terms == null ? "null" : "\"" + terms + "\"", copies, labels);
    }

    @Test
    void aBusinessDesignsItsBillAndEveryRuleIsChecked() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "printdesign", "pd-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "printdesign2", "pd-terms");
        String bearer = owner.bearer();

        call(get(URL + "/options"), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.docTypes[0].code").value("SALES_INVOICE")).andExpect(jsonPath("$.docTypes[0].fields.length()").value(21))
                .andExpect(jsonPath("$.maxCopies").value(5)).andExpect(jsonPath("$.canManage").value(true));
        // Nothing saved: the defaults.
        call(get(URL + DOC), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(false)).andExpect(jsonPath("$.copies").value(1)).andExpect(jsonPath("$.copyLabels[0]").value("Original"))
                .andExpect(jsonPath("$.fields.length()").value(21)).andExpect(jsonPath("$.hasLogo").value(false)).andExpect(jsonPath("$.version").doesNotExist());
        call(get(URL + "/NOPE"), bearer).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRINT_DOCUMENT_TYPE_NOT_FOUND"));

        // Rules.
        String all = "[\"MRP\",\"BATCH_EXPIRY\"]";
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body("[\"MRP\",\"WAT\"]", null, 1, "[\"Original\"]")), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("fields"));
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content("{\"terms\":null,\"copies\":1,\"copyLabels\":[\"Original\"]}"), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("fields"));
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body(all, null, 6, "[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]")), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("copies"));
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body(all, null, 2, "[\"Original\"]")), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("copyLabels"));
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body(all, null, 1, "[\" \"]")), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("copyLabels"));
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body(all, "x".repeat(1001), 1, "[\"Original\"]")), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("terms"));
        // The logo needs a saved design.
        upload(multipart(URL + DOC + "/logo").file(new MockMultipartFile("file", "logo.png", "image/png", PNG)), bearer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRINT_DESIGN_NOT_SAVED"));

        // First save needs no If-Match; the fields keep the reference order; the next save needs the version.
        String saved = call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body("[\"MRP\",\"BATCH_EXPIRY\",\"MRP\"]", "Goods once sold are not taken back.", 2, "[\"Original for buyer\",\"Duplicate for seller\"]")), bearer)
                .andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(true)).andExpect(jsonPath("$.fields.length()").value(2)).andExpect(jsonPath("$.fields[0]").value("BATCH_EXPIRY")).andExpect(jsonPath("$.copies").value(2))
                .andExpect(jsonPath("$.terms").value("Goods once sold are not taken back.")).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(saved, "$.version")).longValue();
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body(all, null, 1, "[\"Original\"]")), bearer).andExpect(status().isConflict());
        call(put(URL + DOC).header("If-Match", "\"" + (version + 5) + "\"").contentType(MediaType.APPLICATION_JSON).content(body(all, null, 1, "[\"Original\"]")), bearer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + DOC).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(body("[]", "", 1, "[\"Original\"]")), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.fields.length()").value(0)).andExpect(jsonPath("$.terms").doesNotExist());
        call(get(URL + DOC), bearer).andExpect(jsonPath("$.saved").value(true)).andExpect(jsonPath("$.version").value(org.hamcrest.Matchers.greaterThan((int) version)));

        // Logo: an image is kept and served; a document that is not an image is refused; removing it works.
        upload(multipart(URL + DOC + "/logo").file(new MockMultipartFile("file", "logo.png", "image/png", PNG)), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.hasLogo").value(true));
        byte[] image = call(get(URL + DOC + "/logo"), bearer).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(image).isEqualTo(PNG);
        upload(multipart(URL + DOC + "/logo").file(new MockMultipartFile("file", "logo.png", "image/png", "not an image".getBytes())), bearer).andExpect(status().isBadRequest());
        call(delete(URL + DOC + "/logo"), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.hasLogo").value(false));
        call(get(URL + DOC + "/logo"), bearer).andExpect(status().isNotFound());

        // Another business sees defaults and no logo; its changes stay its own.
        call(get(URL + DOC), other.bearer()).andExpect(jsonPath("$.saved").value(false)).andExpect(jsonPath("$.fields.length()").value(21));
        call(get(URL + DOC + "/logo"), other.bearer()).andExpect(status().isNotFound());
        call(delete(URL + DOC), other.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(false));
        call(get(URL + DOC), bearer).andExpect(jsonPath("$.saved").value(true));

        // Reset deletes the saved design.
        call(delete(URL + DOC), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(false)).andExpect(jsonPath("$.copies").value(1));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'PRINT_DESIGN'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(5L);
    }

    @Test
    void permissionsFollowThePrintAndDesignPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "printperm", "pd-terms");
        String billing = staffBearer(owner, "BILLING_OPERATOR");
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        call(get(URL + "/options"), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL + "/options"), billing).andExpect(status().isForbidden());
        call(get(URL + DOC), billing).andExpect(status().isForbidden());
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body("[]", null, 1, "[\"Original\"]")), billing).andExpect(status().isForbidden());
        call(delete(URL + DOC), billing).andExpect(status().isForbidden());
        upload(multipart(URL + DOC + "/logo").file(new MockMultipartFile("file", "logo.png", "image/png", PNG)), billing).andExpect(status().isForbidden());
        upload(multipart(URL + DOC + "/logo"), manager).andExpect(status().isBadRequest());
        call(put(URL + DOC).contentType(MediaType.APPLICATION_JSON).content(body("[\"MRP\"]", null, 1, "[\"Original\"]")), manager).andExpect(status().isOk());
        upload(multipart(URL + DOC + "/logo").file(new MockMultipartFile("file", "logo.png", "image/png", PNG)), manager).andExpect(status().isOk());
        // A person who may print can fetch the logo to draw the bill, though not the design page.
        call(get(URL + DOC + "/logo"), billing).andExpect(status().isOk());
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
