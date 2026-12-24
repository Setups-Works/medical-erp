package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.api.RoleDiscountLimits;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Discount limit per role (/api/v1/admin/roles/discount-limits and /{code}/discount-limit, PLT-13) on PostgreSQL 17:
 * list of active roles, set / change / clear with If-Match, decimal rules, no-op save, audit, permissions, the
 * {@link RoleDiscountLimits} facade, the database check, and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=discount-terms"
})
@AutoConfigureMockMvc
class RoleDiscountLimitIntegrationTest {

    private static final String LIST = "/api/v1/admin/roles/discount-limits";
    private static final String AUDIT = "select count(*) from audit_log where entity_type = 'ROLE' "
            + "and entity_id = 'BILLING_OPERATOR' and summary like '%discount limit%'";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    RoleDiscountLimits limits;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void ownerSetsChangesAndClearsALimitWithEveryRuleChecked() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "disc", "discount-terms");
        String bearer = owner.bearer();

        // Every active role, no limit yet, version 0.
        call(get(LIST), bearer, null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].roleCode").value("OWNER"))
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].roleLabel").value("Billing operator"))
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].maxDiscountPct").value((Object) null))
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].version").value(0));
        assertThat(limits(owner, "BILLING_OPERATOR")).isNull();

        // If-Match is required, and the percentage is checked before anything is stored.
        call(put(url("BILLING_OPERATOR")), bearer, "{\"maxDiscountPct\":10}").andExpect(status().isPreconditionRequired());
        for (String bad : new String[] { "100.01", "-0.01", "10.555", "1000", "\"abc\"" }) {
            call(put(url("BILLING_OPERATOR")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":" + bad + "}")
                    .andExpect(status().isBadRequest());
        }
        call(put(url("NOPE")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":10}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IDENTITY_ROLE_NOT_FOUND"));

        // Set: scale 2 in the answer, ETag = version.
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":10}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.roleCode").value("BILLING_OPERATOR"))
                .andExpect(jsonPath("$.maxDiscountPct").value("10.00")).andExpect(jsonPath("$.version").value(1));
        call(get(LIST), bearer, null)
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].maxDiscountPct").value("10.00"))
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].version").value(1));
        assertThat(limits(owner, "BILLING_OPERATOR")).isEqualByComparingTo("10.00");
        assertThat(count(owner, AUDIT)).isEqualTo(1);

        // The same value (however written) changes nothing: same version, no audit entry.
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"1\""), bearer, "{\"maxDiscountPct\":10.0}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        assertThat(count(owner, AUDIT)).isEqualTo(1);

        // A stale screen is refused.
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":12}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        // Change, with a decimal, and the two limits of the range.
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"1\""), bearer, "{\"maxDiscountPct\":12.5}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxDiscountPct").value("12.50"))
                .andExpect(jsonPath("$.version").value(2));
        call(put(url("CASHIER")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":0}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxDiscountPct").value("0.00"));
        call(put(url("PHARMACIST")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":100}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxDiscountPct").value("100.00"));
        // 0 is a cap (no discount at all), not "no cap".
        assertThat(limits(owner, "CASHIER")).isEqualByComparingTo("0");

        // Clear: null removes the cap, the row keeps counting versions.
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"2\""), bearer, "{\"maxDiscountPct\":null}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxDiscountPct").value((Object) null))
                .andExpect(jsonPath("$.version").value(3));
        assertThat(limits(owner, "BILLING_OPERATOR")).isNull();
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"2\""), bearer, "{\"maxDiscountPct\":5}")
                .andExpect(status().isConflict());
        // Clearing a role that never had a limit stores nothing.
        call(put(url("ACCOUNTANT")).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":null}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
        assertThat(count(owner, "select count(*) from role_discount_limit where role = 'ACCOUNTANT'")).isZero();

        // Audit: set, change, clear (three real changes) with before / after.
        assertThat(count(owner, AUDIT)).isEqualTo(3);
        assertThat(auditJson(owner, "after", "to 10.00%")).contains("\"maxDiscountPct\": \"10.00\"");
        assertThat(auditJson(owner, "before", "to 12.50%")).contains("\"maxDiscountPct\": \"10.00\"");
        assertThat(auditJson(owner, "after", "Removed the discount limit")).contains("\"maxDiscountPct\": null");

        // Roles created later and archived roles: a custom role shows up, an archived one doesn't.
        String created = call(post("/api/v1/admin/roles"), bearer, "{\"label\":\"Night staff\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String custom = JsonPath.read(created, "$.code");
        call(get(LIST), bearer, null).andExpect(jsonPath("$[?(@.roleCode == '" + custom + "')].roleLabel")
                .value("Night staff"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/admin/roles/" + custom).header("Authorization", bearer)).andExpect(status().isNoContent());
        call(get(LIST), bearer, null).andExpect(jsonPath("$[?(@.roleCode == '" + custom + "')]").isEmpty());
        call(put(url(custom)).header("If-Match", "\"0\""), bearer, "{\"maxDiscountPct\":5}")
                .andExpect(status().isNotFound());

        // The database refuses a value outside 0..100 even if the code were wrong.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                update role_discount_limit set max_discount_pct = 100.5 where role = 'CASHIER'""")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void readingNeedsRoleViewAndChangingNeedsRoleManage() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discperm", "discount-terms");
        String manager = staffBearer(owner, "BRANCH_MANAGER");

        call(get(LIST), manager, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(put(url("CASHIER")).header("If-Match", "\"0\""), manager, "{\"maxDiscountPct\":5}")
                .andExpect(status().isForbidden());
        call(get(LIST), null, null).andExpect(status().isUnauthorized());
        assertThat(count(owner, "select count(*) from role_discount_limit")).isZero();

        // Give the branch manager view only: may read, still may not change.
        call(put("/api/v1/admin/permissions/identity.role.view/roles/BRANCH_MANAGER"), owner.bearer(), null)
                .andExpect(status().isOk());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> null);
        String viewer = staffBearer(owner, "BRANCH_MANAGER");
        call(get(LIST), viewer, null).andExpect(status().isOk());
        call(put(url("CASHIER")).header("If-Match", "\"0\""), viewer, "{\"maxDiscountPct\":5}")
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherTenantsLimitsAndRolesAreNeverVisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "disca", "discount-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "discb", "discount-terms");

        String created = call(post("/api/v1/admin/roles"), a.bearer(), "{\"label\":\"Tenant A only\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String aRole = JsonPath.read(created, "$.code");
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"0\""), a.bearer(), "{\"maxDiscountPct\":15}")
                .andExpect(status().isOk());
        call(put(url(aRole)).header("If-Match", "\"0\""), a.bearer(), "{\"maxDiscountPct\":8}").andExpect(status().isOk());

        // B sees its own roles without A's custom role, and no limit on the shared default role.
        call(get(LIST), b.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].maxDiscountPct").value((Object) null))
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].version").value(0))
                .andExpect(jsonPath("$[?(@.roleCode == '" + aRole + "')]").isEmpty());
        // A's role code is 404 for B, as if it did not exist, for a read-after-write and for a save.
        call(put(url(aRole)).header("If-Match", "\"1\""), b.bearer(), "{\"maxDiscountPct\":1}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("IDENTITY_ROLE_NOT_FOUND"));
        // B's save on the shared default role starts at its own version 0 and doesn't touch A's.
        call(put(url("BILLING_OPERATOR")).header("If-Match", "\"0\""), b.bearer(), "{\"maxDiscountPct\":20}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        call(get(LIST), a.bearer(), null)
                .andExpect(jsonPath("$[?(@.roleCode == 'BILLING_OPERATOR')].maxDiscountPct").value("15.00"));

        // The facade is per tenant too.
        assertThat(limits(a, "BILLING_OPERATOR")).isEqualByComparingTo("15");
        assertThat(limits(b, "BILLING_OPERATOR")).isEqualByComparingTo("20");
        assertThat(limits(b, aRole)).isNull();
        assertThat(count(b, "select count(*) from role_discount_limit where tenant_id = '" + a.tenantId() + "'"))
                .isZero();
    }

    @Test
    void currentUserCapIsTheStrictestAssignedRoleAndTenantScoped() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "roleusera", "discount-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "roleuserb", "discount-terms");
        saveLimit(a, "OWNER", "12");
        saveLimit(a, "BILLING_OPERATOR", "5");
        saveLimit(a, "PHARMACIST", "8");
        saveLimit(b, "OWNER", "25");

        AppUser staff = TenantContext.callAs(a.tenantId(), a.userId(), () -> users.save(new AppUser(a.tenantId(),
                UUID.randomUUID() + "@staff.test", passwordEncoder.encode("staff-pass-12345"), "Multi-role staff",
                Set.of("BILLING_OPERATOR", "PHARMACIST"), Instant.now())));

        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), limits::currentUserMaxDiscountPct))
                .contains(new BigDecimal("12.00"));
        assertThat(TenantContext.callAs(a.tenantId(), staff.getId(), limits::currentUserMaxDiscountPct))
                .contains(new BigDecimal("5.00"));
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), limits::currentUserMaxDiscountPct))
                .contains(new BigDecimal("25.00"));
    }

    // ------------------------------------------------------------------ helpers

    private void saveLimit(SignedUp who, String role, String pct) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into role_discount_limit (tenant_id, role, max_discount_pct, created_at, updated_at)
                values (?, ?, ?, now(), now())""", who.tenantId(), role, new BigDecimal(pct)));
    }

    private static String url(String role) {
        return "/api/v1/admin/roles/" + role + "/discount-limit";
    }

    private BigDecimal limits(SignedUp who, String role) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> limits.maxDiscountPct(role).orElse(null));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String body) throws Exception {
        if (bearer != null) {
            req.header("Authorization", bearer);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req);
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

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private String auditJson(SignedUp who, String column, String summaryPart) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select " + column + "::text from audit_log where entity_type = 'ROLE' and entity_id = 'BILLING_OPERATOR' "
                        + "and summary like ?", String.class, "%" + summaryPart + "%"));
    }
}
