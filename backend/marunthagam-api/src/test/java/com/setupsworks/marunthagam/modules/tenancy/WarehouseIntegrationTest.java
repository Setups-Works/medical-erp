package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Warehouses (MKT-06, CAT-27) on PostgreSQL 17: add and change under If-Match, code and name unique per branch, the
 * branch can't change, made inactive not deleted, audit entries and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=wh-terms"
})
@AutoConfigureMockMvc
class WarehouseIntegrationTest {

    private static final String WAREHOUSES = "/api/v1/warehouses";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void warehouseRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "whowner", "wh-terms");
        UUID branch = branch(owner);

        String made = create(owner, branch, "mnw-1", "Main godown", false).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.code").value("MNW-1"))
                .andExpect(jsonPath("$.coldRoom").value(false)).andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(made, "$.id"));
        create(owner, branch, "COLD", "Cold room", true).andExpect(status().isCreated())
                .andExpect(jsonPath("$.coldRoom").value(true));

        // Code and name are unique inside the branch, whatever the case.
        create(owner, branch, "MNW-1", "Another", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_WAREHOUSE_CODE_TAKEN"));
        create(owner, branch, "OTHER", "MAIN GODOWN", false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_WAREHOUSE_NAME_TAKEN"));
        create(owner, branch, "bad code", "Odd", false).andExpect(status().isBadRequest());
        create(owner, branch, "OK", "  ", false).andExpect(status().isBadRequest());
        create(owner, UUID.randomUUID(), "OK", "Lost", false).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));

        call(get(WAREHOUSES), owner).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Cold room")).andExpect(jsonPath("$[0].branchName").isNotEmpty());
        call(get(WAREHOUSES + "?branchId=" + UUID.randomUUID()), owner).andExpect(jsonPath("$.length()").value(0));

        // Whole-value update under If-Match; unchanged save keeps the version; stale version and no If-Match refused.
        save(owner, id, 0, branch, "MNW-1", "Main godown", false, true).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"0\""));
        save(owner, id, 0, branch, "MNW-1", "Main store", false, true).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.name").value("Main store"));
        save(owner, id, 0, branch, "MNW-1", "Stale", false, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        save(owner, id, 1, branch, "COLD", "Main store", false, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_WAREHOUSE_CODE_TAKEN"));
        mvc.perform(put(WAREHOUSES + "/" + id).header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body(branch, "MNW-1", "X", false, true)))
                .andExpect(status().isPreconditionRequired());

        // Deactivated, never deleted: still listed under active=false, gone from active=true.
        save(owner, id, 1, branch, "MNW-1", "Main store", false, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        call(get(WAREHOUSES + "?active=true"), owner).andExpect(jsonPath("$.length()").value(1));
        call(get(WAREHOUSES + "?active=false"), owner).andExpect(jsonPath("$.length()").value(1));

        // Audit: one entry per real change; the unchanged save wrote none.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'WAREHOUSE'")).isEqualTo(4);
    }

    @Test
    void theBranchOfAWarehouseNeverChanges() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "whbranch", "wh-terms");
        UUID branch = branch(owner);
        UUID id = UUID.fromString(JsonPath.read(create(owner, branch, "A1", "Rack room", false).andReturn().getResponse()
                .getContentAsString(), "$.id"));

        save(owner, id, 0, UUID.randomUUID(), "A1", "Rack room 2", false, true).andExpect(status().isOk());
        assertThat(count(owner, "select count(*) from warehouse where branch_id = '" + branch + "'")).isEqualTo(1);
    }

    @Test
    void anotherBusinessSeesNothingAndChangesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "whtenanta", "wh-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "whtenantb", "wh-terms");
        UUID branchA = branch(a);
        UUID branchB = branch(b);
        UUID id = UUID.fromString(JsonPath.read(create(a, branchA, "A1", "Godown", false).andReturn().getResponse()
                .getContentAsString(), "$.id"));

        call(get(WAREHOUSES), b).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        save(b, id, 0, branchB, "A1", "Taken over", false, false).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_WAREHOUSE_NOT_FOUND"));
        create(b, branchA, "B1", "Into A's branch", false).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));
        assertThat(count(a, "select count(*) from warehouse where is_active")).isEqualTo(1);
    }

    @Test
    void signedOutIsRefused() throws Exception {
        mvc.perform(get(WAREHOUSES)).andExpect(status().isUnauthorized());
        mvc.perform(post(WAREHOUSES).contentType(MediaType.APPLICATION_JSON)
                .content(body(UUID.randomUUID(), "A", "A", false, true))).andExpect(status().isUnauthorized());
    }

    /** A signed-up business has no branch yet: add a company and a head office the way the books tests do. */
    private UUID branch(SignedUp who) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, who.tenantId(), company);
            return null;
        });
        return branch;
    }

    private static String body(UUID branch, String code, String name, boolean cold, boolean active) {
        return "{\"branchId\":\"%s\",\"code\":\"%s\",\"name\":\"%s\",\"coldRoom\":%s,\"active\":%s}"
                .formatted(branch, code, name, cold, active);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions create(SignedUp who, UUID branch, String code, String name, boolean cold) throws Exception {
        return call(post(WAREHOUSES).contentType(MediaType.APPLICATION_JSON).content(body(branch, code, name, cold, true)),
                who);
    }

    private ResultActions save(SignedUp who, UUID id, long version, UUID branch, String code, String name, boolean cold,
            boolean active) throws Exception {
        return call(put(WAREHOUSES + "/" + id).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(body(branch, code, name, cold, active)), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }
}
