package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;

import net.minidev.json.JSONValue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Staging reset (Hub #139): infrastructure/scripts/reset-seed-tenants.sql empties a seed tenant (user email ending in
 * @seed.example), suspends it, keeps its audit trail, and never touches another tenant.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=reset-terms"
})
@AutoConfigureMockMvc
class SeedResetIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AdminSql admin;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void resetEmptiesOnlySeedTenantsAndKeepsTheAuditTrail() throws Exception {
        SignedUp real = CrossTenantSupport.signUp(mvc, "realshop", "reset-terms");
        UUID seedTenant = signUpSeedTenant();
        String seedToken = login(seedTenant);

        for (String path : List.of("$.items", "$.suppliers", "$.customers")) {
            String url = path.equals("$.items") ? "/api/v1/items" : path.equals("$.suppliers") ? "/api/v1/suppliers" : "/api/v1/customers";
            List<Object> records = JsonPath.parse(new File("../../scripts/dev/seed-staging.data.json")).read(path);
            for (Object r : records.subList(0, 3)) {
                mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(JSONValue.toJSONString(r))
                        .header("Authorization", "Bearer " + seedToken)).andExpect(status().isCreated());
            }
            mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(JSONValue.toJSONString(records.get(0)).replace("(demo)", "(real)").replace("SEED001", "REAL001"))
                    .header("Authorization", real.bearer())).andExpect(status().isCreated());
        }
        long auditBefore = count("audit_log", seedTenant);
        assertThat(auditBefore).isPositive();
        assertThat(count("item", seedTenant)).isEqualTo(3);

        admin.jdbc().execute(Files.readString(new File("../../infrastructure/scripts/reset-seed-tenants.sql").toPath()));

        assertThat(count("item", seedTenant)).isZero();
        assertThat(count("party", seedTenant)).isZero();
        assertThat(count("audit_log", seedTenant)).isEqualTo(auditBefore);                       // audit is never deleted
        assertThat(admin.jdbc().queryForObject("select status from tenant where id = ?", String.class, seedTenant)).isEqualTo("SUSPENDED");
        assertThat(count("item", real.tenantId())).isEqualTo(1);                                  // a real tenant is untouched
        assertThat(admin.jdbc().queryForObject("select status from tenant where id = ?", String.class, real.tenantId())).isEqualTo("ACTIVE");
    }

    private long count(String table, UUID tenant) {
        return admin.jdbc().queryForObject("select count(*) from " + table + " where tenant_id = ?", Long.class, tenant);
    }

    private UUID signUpSeedTenant() throws Exception {
        String email = "seed-" + UUID.randomUUID() + "@seed.example";
        String body = """
                {"ownerName":"Seed Owner","mobile":"%s","email":"%s","password":"seed-pass-12345",
                 "businessName":"Seed Medicals","stateCode":"33","startWith":"TRIAL","acceptedTermsVersion":"reset-terms"}"""
                .formatted(CrossTenantSupport.uniqueMobile(), email);
        String json = mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        seedLogin = JsonPath.read(json, "$.accessToken");
        return UUID.fromString(JsonPath.read(json, "$.user.tenantId"));
    }

    private String seedLogin;

    private String login(UUID tenant) {
        return seedLogin;
    }
}
