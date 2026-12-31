package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Head-office control for chains (PLT-29) on PostgreSQL 17: pushes with a per-outlet log, the override policy and outlet overrides. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sp-terms"
})
@AutoConfigureMockMvc
class CentralControlIntegrationTest {

    private static final String URL = "/api/v1/central-control";
    private static final String PASS = "tenant-pass-123";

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

    private ResultActions login(String email, String device) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).header("User-Agent", device).with(r -> {
            r.setRemoteAddr("10.4.4.4");
            return r;
        }).content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, PASS)));
    }

    private String staff(SignedUp owner, String role) {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode(PASS), "Staff " + role, Set.of(role), Instant.now())));
        return email;
    }

    private String bearer(String email) throws Exception {
        return "Bearer " + JsonPath.read(login(email, "StaffBrowser/1.0").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String push(UUID id, String entity, String note) {
        return "{\"id\":\"%s\",\"entity\":\"%s\",\"note\":%s}".formatted(id, entity, note == null ? "null" : "\"" + note + "\"");
    }

    private UUID outlet(SignedUp owner, UUID company, String code, boolean head, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', ?, ?)",
                id, owner.tenantId(), company, name, code, head, now, now));
        return id;
    }

    @Test
    void headOfficePushesToOutletsAndTheLogShowsEachOutlet() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chain1", "sp-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "chain2", "sp-terms");
        String b = owner.bearer();
        UUID company = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Chain Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', ?, ?)", company, owner.tenantId(), now, now));
        UUID head = outlet(owner, company, "HQ", true, "Head office");
        UUID north = outlet(owner, company, "NORTH", false, "North outlet");
        UUID south = outlet(owner, company, "SOUTH", false, "South outlet");
        UUID device = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into device (id, tenant_id, branch_id, name, status, created_at, updated_at) values (?, ?, ?, 'South counter', 'ACTIVE', ?, ?)", device, owner.tenantId(), south, now, now));

        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.entities.length()").value(5)).andExpect(jsonPath("$.outlets.length()").value(3)).andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.policy[?(@.entity=='ITEM')].fields[0].allowed").value(org.hamcrest.Matchers.contains(false)))
                .andExpect(jsonPath("$.entities[?(@.code=='USER')].changedSincePush").value(org.hamcrest.Matchers.contains(true)));

        // A push goes to every outlet but head office; the one with an unsynced computer waits.
        UUID p1 = Uuids.v7();
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content(push(p1, "USER", "First")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.outlets.length()").value(2))
                .andExpect(jsonPath("$.outlets[?(@.branchName=='North outlet')].status").value(org.hamcrest.Matchers.contains("DELIVERED")))
                .andExpect(jsonPath("$.outlets[?(@.branchName=='South outlet')].status").value(org.hamcrest.Matchers.contains("PENDING")));
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content(push(p1, "USER", "First")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(p1.toString()));
        call(get(URL), b).andExpect(jsonPath("$.entities[?(@.code=='USER')].lastPush.pendingOutlets").value(org.hamcrest.Matchers.contains(1))).andExpect(jsonPath("$.entities[?(@.code=='USER')].changedSincePush").value(org.hamcrest.Matchers.contains(false)));
        // The South computer syncs after the push: the outlet has it, and an identical push is refused.
        TenantContext.runAsSystem(() -> jdbc.update("update device set last_sync_at = now() + interval '1 minute' where id = ?", device));
        call(get(URL + "/pushes"), b).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].outlets[?(@.status=='DELIVERED')]").value(org.hamcrest.Matchers.hasSize(2)));
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content(push(Uuids.v7(), "USER", null)), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CENTRAL_NOTHING_CHANGED"));
        // A new person is a change; push to one outlet only.
        String manager = bearer(staff(owner, "BRANCH_MANAGER"));
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"entity\":\"USER\",\"branchIds\":[\"%s\"]}".formatted(Uuids.v7(), north)), b).andExpect(status().isCreated()).andExpect(jsonPath("$.outlets.length()").value(1));
        call(get(URL + "/pushes?branchId=" + south), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "/pushes?entity=ITEM"), b).andExpect(jsonPath("$.totalItems").value(0));
        // Checks.
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content(push(Uuids.v7(), "NOPE", null)), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("entity"));
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"entity\":\"USER\",\"branchIds\":[\"%s\"]}".formatted(Uuids.v7(), Uuids.v7())), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("branchIds"));
        call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content("{\"entity\":\"USER\"}"), b).andExpect(status().isBadRequest());

        // Overrides: refused until the policy allows the field; then one per record, field and outlet.
        String ownerId = owner.userId().toString();
        String ov = "{\"id\":\"%s\",\"branchId\":\"%s\",\"entity\":\"USER\",\"entityId\":\"%s\",\"field\":\"branches\",\"value\":\"%s\"}";
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), north, ownerId, "North only")), manager).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CENTRAL_OVERRIDE_NOT_ALLOWED"));
        call(put(URL + "/policy").contentType(MediaType.APPLICATION_JSON).content("{\"changes\":[{\"entity\":\"USER\",\"field\":\"nope\",\"allowed\":true}]}"), b).andExpect(status().isBadRequest());
        call(put(URL + "/policy").contentType(MediaType.APPLICATION_JSON).content("{\"changes\":[{\"entity\":\"USER\",\"field\":\"branches\",\"allowed\":true}]}"), b).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.entity=='USER')].fields[0].allowed").value(org.hamcrest.Matchers.contains(true)));
        UUID oid = Uuids.v7();
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(oid, north, ownerId, "North only")), manager).andExpect(status().isOk()).andExpect(jsonPath("$.value").value("North only")).andExpect(jsonPath("$.branchName").value("North outlet")).andExpect(jsonPath("$.fieldLabel").isNotEmpty());
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), north, ownerId, "Changed")), manager).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(oid.toString())).andExpect(jsonPath("$.value").value("Changed"));
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), north, Uuids.v7(), "x")), manager).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("entityId"));
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), north, ownerId, " ")), manager).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("value"));
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), Uuids.v7(), ownerId, "x")), manager).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("branchId"));
        call(get(URL + "/records?entity=USER&q=staff"), b).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        call(get(URL + "/overrides?branchId=" + north), b).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].entityLabel").isNotEmpty());
        call(get(URL), b).andExpect(jsonPath("$.outlets[?(@.code=='NORTH')].overrides").value(org.hamcrest.Matchers.contains(1)));
        // Another business sees none of this and cannot touch it.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.outlets.length()").value(0)).andExpect(jsonPath("$.entities[?(@.code=='USER')].lastPush").value(org.hamcrest.Matchers.contains((Object) null)));
        call(get(URL + "/overrides"), other.bearer()).andExpect(jsonPath("$.length()").value(0));
        call(delete(URL + "/overrides/" + oid), other.bearer()).andExpect(status().isNotFound());
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), north, other.userId(), "x")), other.bearer()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("branchId"));
        // Only head office clears an override; turning the field off removes what is left.
        call(delete(URL + "/overrides/" + oid), manager).andExpect(status().isForbidden());
        call(delete(URL + "/overrides/" + oid), b).andExpect(status().isNoContent());
        call(delete(URL + "/overrides/" + oid), b).andExpect(status().isNotFound());
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content(ov.formatted(Uuids.v7(), south, ownerId, "South")), manager).andExpect(status().isOk());
        call(put(URL + "/policy").contentType(MediaType.APPLICATION_JSON).content("{\"changes\":[{\"entity\":\"USER\",\"field\":\"branches\",\"allowed\":false}]}"), b).andExpect(status().isOk());
        call(get(URL + "/overrides"), b).andExpect(jsonPath("$.length()").value(0));
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type in ('CENTRAL_PUSH','OUTLET_OVERRIDE','OUTLET_POLICY')", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(6L);
        assertThat(head).isNotNull();
    }

    @Test
    void permissionsFollowTheCentralPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "chain3", "sp-terms");
        String billing = bearer(staff(owner, "BILLING_OPERATOR"));
        String manager = bearer(staff(owner, "BRANCH_MANAGER"));
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        for (String t : new String[] { billing, manager }) {
            call(get(URL), t).andExpect(status().isForbidden());
            call(get(URL + "/pushes"), t).andExpect(status().isForbidden());
            call(get(URL + "/overrides"), t).andExpect(status().isForbidden());
            call(get(URL + "/records?entity=USER"), t).andExpect(status().isForbidden());
            call(post(URL + "/pushes").contentType(MediaType.APPLICATION_JSON).content(push(Uuids.v7(), "USER", null)), t).andExpect(status().isForbidden());
            call(put(URL + "/policy").contentType(MediaType.APPLICATION_JSON).content("{\"changes\":[]}"), t).andExpect(status().isForbidden());
            call(delete(URL + "/overrides/" + Uuids.v7()), t).andExpect(status().isForbidden());
        }
        call(post(URL + "/overrides").contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\"}".formatted(Uuids.v7())), billing).andExpect(status().isForbidden());
    }
}
