package com.setupsworks.marunthagam.modules.catalog;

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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Medicine details history (/masters/items/[id], CAT-20) on PostgreSQL 17: the entries of one medicine, newest first,
 * with the changed values and the person's name; a billing operator may read it (catalog.item.view); another tenant
 * gets 404. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ItemHistoryIntegrationTest {

    private static final String URL = "/api/v1/items/";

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
    void historyOfOneMedicine() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "itemhist", "items-terms");
        UUID id = item(owner, "Paracip 650 Tablet");
        UUID other = item(owner, "Another Tablet");

        // Nothing changed yet: an empty list, not an error.
        mvc.perform(get(URL + id + "/history").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        String body = "{\"name\":\"Paracip 650 Tablet\",\"schedule\":\"H\",\"rxRequired\":true,\"active\":true}";
        mvc.perform(put(URL + id).header("Authorization", owner.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        mvc.perform(put(URL + other).header("Authorization", owner.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Another Tablet 2\",\"active\":true}"))
                .andExpect(status().isOk());

        // Only this medicine's entry, with the changed values.
        mvc.perform(get(URL + id + "/history").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("UPDATE"))
                .andExpect(jsonPath("$[0].actionLabel").exists())
                .andExpect(jsonPath("$[0].summary").value("Changed medicine Paracip 650 Tablet"))
                .andExpect(jsonPath("$[0].after.schedule").value("H"))
                .andExpect(jsonPath("$[0].userName").isNotEmpty());

        mvc.perform(get(URL + id + "/history?size=0").header("Authorization", owner.bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(URL + UUID.randomUUID() + "/history").header("Authorization", owner.bearer()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
    }

    @Test
    void permissionAndAnotherTenantsMedicine() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "itemhista", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "itemhistb", "items-terms");
        UUID id = item(a, "Tenant A Tablet");

        // Another tenant sees 404, as if the medicine did not exist (cross-tenant test).
        mvc.perform(get(URL + id + "/history").header("Authorization", b.bearer())).andExpect(status().isNotFound());

        // A billing operator may read the history (catalog.item.view), no audit permission needed.
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(a.tenantId(), a.userId(), () -> users.save(new AppUser(a.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff Billing", Set.of("BILLING_OPERATOR"), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(get(URL + id + "/history").header("Authorization", "Bearer " + JsonPath.read(res, "$.accessToken")))
                .andExpect(status().isOk());
    }

    private UUID item(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, ?, ?)""",
                id, owner.tenantId(), name, now, now));
        return id;
    }
}
