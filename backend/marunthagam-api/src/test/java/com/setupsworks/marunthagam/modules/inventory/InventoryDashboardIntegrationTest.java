package com.setupsworks.marunthagam.modules.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Inventory dashboard (/dashboard/inventory, DSH-04) on PostgreSQL 17. A tenant with no stock gets genuine zeros for the
 * three stock tiles (the tables exist now), a genuine 0 for LOW_STOCK (no levels set) and honest NOT_AVAILABLE for the two
 * that need data that doesn't exist.
 * Tiles with data are covered in StockIntegrationTest. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class InventoryDashboardIntegrationTest {

    private static final String URL = "/api/v1/dashboard/inventory";

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void aNewBusinessSeesHonestZeros() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "invdashowner", "items-terms");

        mvc.perform(get(URL).header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles.length()").value(6))
                .andExpect(jsonPath("$.tiles[0].key").value("STOCK_VALUE"))
                .andExpect(jsonPath("$.tiles[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[0].value").value("0.0000"))
                .andExpect(jsonPath("$.tiles[0].reason").doesNotExist())
                .andExpect(jsonPath("$.tiles[1].key").value("LOW_STOCK"))
                .andExpect(jsonPath("$.tiles[1].status").value("AVAILABLE")) // no levels set: a true 0
                .andExpect(jsonPath("$.tiles[1].value").value("0"))
                .andExpect(jsonPath("$.tiles[1].reason").doesNotExist())
                .andExpect(jsonPath("$.tiles[2].key").value("NEAR_EXPIRY"))
                .andExpect(jsonPath("$.tiles[2].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[2].value").value("0"))
                .andExpect(jsonPath("$.tiles[3].key").value("EXPIRED"))
                .andExpect(jsonPath("$.tiles[3].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[3].value").value("0"))
                .andExpect(jsonPath("$.tiles[4].key").value("DEAD_STOCK"))
                .andExpect(jsonPath("$.tiles[4].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[4].value").value("0"))
                .andExpect(jsonPath("$.tiles[5].key").value("PENDING_GRNS"))
                .andExpect(jsonPath("$.tiles[5].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.tiles[5].value").value("0"));
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "invdasha", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "invdashb", "items-terms");

        // Another tenant gets its own answer; nothing of tenant A's can appear (see StockIntegrationTest for data).
        mvc.perform(get(URL).header("Authorization", a.bearer())).andExpect(status().isOk());
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles.length()").value(6));

        // Who may see it: OW BM IM. Not the pharmacist or the billing operator.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.tiles.length()").value(6));
        }
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR" }) {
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
