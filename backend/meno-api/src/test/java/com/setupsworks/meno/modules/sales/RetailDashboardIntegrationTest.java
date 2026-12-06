package com.setupsworks.meno.modules.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Retail dashboard (/dashboard/retail, DSH-02) on PostgreSQL 17. There are no sales invoices, collections or returns yet, so every
 * tile is NOT_AVAILABLE with a null value. The dashboard reads no tenant data, so the cross-tenant check proves both
 * tenants get the same honest answer and that the tenant comes from the token. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class RetailDashboardIntegrationTest {

    private static final String URL = "/api/v1/dashboard/retail";

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void ownerSeesEveryTileAsNotAvailable() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "retdashowner", "items-terms");

        mvc.perform(get(URL).header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles.length()").value(5))
                .andExpect(jsonPath("$.tiles[0].key").value("COUNTER_SALES"))
                .andExpect(jsonPath("$.tiles[1].key").value("BILLS_TODAY"))
                .andExpect(jsonPath("$.tiles[2].key").value("COLLECTIONS_BY_MODE"))
                .andExpect(jsonPath("$.tiles[3].key").value("RETURNS"))
                .andExpect(jsonPath("$.tiles[4].key").value("TOP_ITEMS"))
                .andExpect(jsonPath("$.tiles[*].status").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("NOT_AVAILABLE"))))
                .andExpect(jsonPath("$.tiles[*].value").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.nullValue())))
                .andExpect(jsonPath("$.tiles[0].reason").value("Needs counter bills (not built yet)."));
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "retdasha", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "retdashb", "items-terms");

        // Another tenant gets its own (identical, empty) answer; nothing of tenant A's can appear.
        mvc.perform(get(URL).header("Authorization", a.bearer())).andExpect(status().isOk());
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles.length()").value(5));

        // Who may see it: OW BM PH BO. Not the accountant or the inventory manager.
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.tiles.length()").value(5));
        }
        for (String role : new String[] { "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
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
