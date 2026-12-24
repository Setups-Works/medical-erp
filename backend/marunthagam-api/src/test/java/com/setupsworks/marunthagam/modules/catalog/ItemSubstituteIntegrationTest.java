package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Substitute medicines (/masters/items/[id]/substitutes, CAT-09) on PostgreSQL 17: the same salts and strengths in the
 * same dosage form match whatever the spelling, case, spacing or order; a different strength, form or business does not;
 * inactive medicines are left out; no composition or dosage form says why; the facade POS will use; permissions and
 * cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ItemSubstituteIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    CatalogFacade catalog;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void matchesSameSaltsStrengthAndForm() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "subsowner", "items-terms");
        UUID source = item(o, "Calpol 500", "Paracetamol 500mg + Caffeine 30mg", "Tablet", "H", true);
        UUID same = item(o, "Dolo Plus", "caffeine 30 MG+  paracetamol 500 mg", "tablet", "H", true);
        UUID bracketed = item(o, "Calpol brackets", "Paracetamol (500mg) + Caffeine (30mg)", "Tablet", "H", true);
        UUID otherSchedule = item(o, "Pacimol C", "Paracetamol 500mg + Caffeine 30mg", "Tablet", "OTC", false);
        item(o, "Calpol 650", "Paracetamol 650mg + Caffeine 30mg", "Tablet", "H", true); // other strength
        item(o, "Calpol syrup", "Paracetamol 500mg + Caffeine 30mg", "Syrup", "H", true); // other form
        item(o, "Paracetamol only", "Paracetamol 500mg", "Tablet", "H", true); // fewer salts
        UUID inactive = item(o, "Old Calpol", "Paracetamol 500mg + Caffeine 30mg", "Tablet", "H", true);
        UUID discontinued = item(o, "Stopped Calpol", "Paracetamol 500mg + Caffeine 30mg", "Tablet", "H", true);
        UUID noForm = item(o, "No form", "Paracetamol 500mg + Caffeine 30mg", null, "H", true);
        UUID noComposition = item(o, "No salts", null, "Tablet", "H", true);
        UUID blankSalts = item(o, "Blank salts", " + ", "Tablet", "H", true);
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("update item set is_active = false where id = ?", inactive);
            jdbc.update("update item set discontinued_at = current_date, discontinued_reason = 'stopped' where id = ?", discontinued);
            return null;
        });

        call(source, o).andExpect(status().isOk()).andExpect(jsonPath("$.item.name").value("Calpol 500"))
                .andExpect(jsonPath("$.unavailableReason").doesNotExist())
                .andExpect(jsonPath("$.truncated").value(false))
                // by name, inactive and the medicine itself left out, form and spacing ignored, no-form medicine not matched
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].name").value("Calpol brackets"))
                .andExpect(jsonPath("$.items[0].scheduleDiffers").value(false))
                .andExpect(jsonPath("$.items[1].name").value("Dolo Plus"))
                .andExpect(jsonPath("$.items[2].name").value("Pacimol C"))
                .andExpect(jsonPath("$.items[2].scheduleDiffers").value(true))
                .andExpect(jsonPath("$.items[3].name").value("Stopped Calpol"))
                .andExpect(jsonPath("$.items[3].discontinued").value(true));
        call(same, o).andExpect(jsonPath("$.items.length()").value(4));

        call(noForm, o).andExpect(status().isOk()).andExpect(jsonPath("$.unavailableReason").value("NO_DOSAGE_FORM"))
                .andExpect(jsonPath("$.items.length()").value(0));
        call(noComposition, o).andExpect(jsonPath("$.unavailableReason").value("NO_COMPOSITION"));
        call(blankSalts, o).andExpect(jsonPath("$.unavailableReason").value("NO_COMPOSITION"));
        call(UUID.randomUUID(), o).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));

        // The facade POS will use: active, not discontinued, by name; nothing for a medicine without salts or form.
        List<UUID> ids = TenantContext.callAs(o.tenantId(), o.userId(), () -> catalog.substituteIds(source));
        assertThat(ids).containsExactly(bracketed, same, otherSchedule);
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> catalog.substituteIds(noForm))).isEmpty();
        assertThat(TenantContext.callAs(o.tenantId(), o.userId(), () -> catalog.substituteIds(UUID.randomUUID()))).isEmpty();
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "subsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "subsb", "items-terms");
        UUID inA = item(a, "A one", "Cetirizine 10mg", "Tablet", null, null);
        item(a, "A two", "Cetirizine 10mg", "Tablet", null, null);
        UUID inB = item(b, "B one", "Cetirizine 10mg", "Tablet", null, null);

        // Another business's medicine is a 404, and its own list never includes A's medicines.
        call(inA, b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        call(inB, b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(inA, a).andExpect(jsonPath("$.items.length()").value(1));

        // Reading needs catalog.item.view: a billing operator has it, an accountant does not.
        mvc.perform(get("/api/v1/items/" + inA + "/substitutes").header("Authorization", staffBearer(a, "BILLING_OPERATOR")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/items/" + inA + "/substitutes").header("Authorization", staffBearer(a, "ACCOUNTANT")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get("/api/v1/items/" + inA + "/substitutes")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private org.springframework.test.web.servlet.ResultActions call(UUID id, SignedUp who) throws Exception {
        return mvc.perform(get("/api/v1/items/" + id + "/substitutes").header("Authorization", who.bearer()));
    }

    private UUID item(SignedUp who, String name, String composition, String form, String schedule, Boolean rx) {
        UUID id = UUID.randomUUID();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, composition, dosage_form, schedule, rx_required, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, composition, form, schedule, rx));
        return id;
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
