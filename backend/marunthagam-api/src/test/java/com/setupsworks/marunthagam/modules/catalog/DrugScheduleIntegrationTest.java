package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

/**
 * Drug classification (/masters/schedules, CAT-03) on PostgreSQL 17: the platform schedules with nothing confirmed by
 * default (Marunthagam ships no statutory values), recording rules per schedule under If-Match (version 0 while nothing is
 * recorded), medicine counts, audit, the new catalog.schedule.manage permission (owner and pharmacist only) and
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
class DrugScheduleIntegrationTest {

    private static final String URL = "/api/v1/drug-schedules";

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
    void nothingConfirmedByDefaultThenRecorded() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "schedowner", "items-terms");

        // Every platform schedule, in list order, none confirmed, no medicines yet.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.items[0].code").value("OTC")).andExpect(jsonPath("$.items[5].code").value("NDPS"))
                .andExpect(jsonPath("$.items[2].code").value("H")).andExpect(jsonPath("$.items[2].rxRequired").doesNotExist())
                .andExpect(jsonPath("$.items[2].registerRequired").doesNotExist())
                .andExpect(jsonPath("$.items[2].retentionYears").doesNotExist())
                .andExpect(jsonPath("$.items[2].version").value(0)).andExpect(jsonPath("$.items[2].itemCount").value(0))
                .andExpect(jsonPath("$.unclassifiedItemCount").value(0));

        // Medicine counts: two under H, one classified OTC, one with no schedule yet.
        item(owner, "A", "H");
        item(owner, "B", "H");
        item(owner, "C", "OTC");
        item(owner, "D", null);
        call(get(URL), owner).andExpect(jsonPath("$.items[2].itemCount").value(2))
                .andExpect(jsonPath("$.items[0].itemCount").value(1)).andExpect(jsonPath("$.unclassifiedItemCount").value(1));

        // Saving nothing on a schedule with no row changes nothing (no row, no audit entry, still version 0).
        putJson(owner, "H", 0, "{}").andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""));
        assertThat(count(owner, "select count(*) from schedule_rule")).isZero();

        // Record values: the first save creates the row (version 1); later saves bump it.
        putJson(owner, "h", 0, "{\"rxRequired\":true,\"registerRequired\":false,\"retentionYears\":3,\"source\":\"  Pharmacist, 01-12-2026 \"}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.code").value("H")).andExpect(jsonPath("$.rxRequired").value(true))
                .andExpect(jsonPath("$.registerRequired").value(false)).andExpect(jsonPath("$.retentionYears").value(3))
                .andExpect(jsonPath("$.source").value("Pharmacist, 01-12-2026")).andExpect(jsonPath("$.itemCount").value(2));
        putJson(owner, "H", 1, "{\"rxRequired\":true,\"registerRequired\":false,\"retentionYears\":3,\"source\":\"Pharmacist, 01-12-2026\"}")
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        putJson(owner, "H", 1, "{\"rxRequired\":true,\"registerRequired\":true}").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\"")).andExpect(jsonPath("$.retentionYears").doesNotExist())
                .andExpect(jsonPath("$.source").doesNotExist());

        // Stale version, missing If-Match, bad values, unknown schedule.
        putJson(owner, "H", 1, "{\"rxRequired\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(owner, "X", 1, "{\"rxRequired\":true}").andExpect(status().isConflict()); // no row yet: version must be 0
        mvc.perform(put(URL + "/H").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isPreconditionRequired());
        putJson(owner, "H", 2, "{\"retentionYears\":101}").andExpect(status().isBadRequest());
        putJson(owner, "H", 2, "{\"retentionYears\":-1}").andExpect(status().isBadRequest());
        putJson(owner, "NOPE", 0, "{\"rxRequired\":true}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_SCHEDULE_NOT_FOUND"));

        // Audit: one entry per real change, only the changed values.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'SCHEDULE_RULE'")).isEqualTo(2);
        String after = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select after::text from audit_log where entity_type = 'SCHEDULE_RULE' order by at desc limit 1",
                String.class));
        assertThat(after).contains("registerRequired").doesNotContain("rxRequired");

        // The database refuses a retention outside 0-100.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update schedule_rule set retention_years = 500 where schedule_code = 'H'"))).isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "schedsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "schedsb", "items-terms");
        putJson(a, "H1", 0, "{\"rxRequired\":true,\"retentionYears\":3}").andExpect(status().isOk());

        // Another tenant sees nothing recorded for the same schedule, and its own save is its own row.
        call(get(URL), b).andExpect(jsonPath("$.items[3].code").value("H1")).andExpect(jsonPath("$.items[3].rxRequired").doesNotExist())
                .andExpect(jsonPath("$.items[3].version").value(0));
        putJson(b, "H1", 1, "{\"rxRequired\":false}").andExpect(status().isConflict());
        putJson(b, "H1", 0, "{\"rxRequired\":false}").andExpect(status().isOk());
        call(get(URL), a).andExpect(jsonPath("$.items[3].rxRequired").value(true));

        // Owner and pharmacist may record rules; branch manager, inventory manager and billing operator may not.
        String pharmacist = staffBearer(a, "PHARMACIST");
        mvc.perform(get(URL).header("Authorization", pharmacist)).andExpect(status().isOk());
        mvc.perform(put(URL + "/G").header("Authorization", pharmacist).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"rxRequired\":false}")).andExpect(status().isOk());
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "BILLING_OPERATOR" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(put(URL + "/H1").header("Authorization", bearer).header("If-Match", "\"1\"")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"rxRequired\":false}")).andExpect(status().isForbidden());
        }
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions putJson(SignedUp who, String code, long version, String json) throws Exception {
        return call(put(URL + "/" + code).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void item(SignedUp who, String name, String schedule) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, schedule, created_at, updated_at) values (?, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), name, schedule, now, now));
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
