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
import com.setupsworks.marunthagam.modules.tenancy.api.WarehouseDirectory;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Warehouse settings (MKT-06, /admin/warehouses) on PostgreSQL 17: a branch's default receiving and issuing warehouse
 * under If-Match, only an active warehouse of the same branch, a default can't be made inactive, audit entries and
 * cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=whs-terms"
})
@AutoConfigureMockMvc
class WarehouseSettingIntegrationTest {

    private static final String SETTINGS = "/api/v1/warehouse-settings";
    private static final String WAREHOUSES = "/api/v1/warehouses";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WarehouseDirectory directory;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void defaultsAreSetUnderIfMatchAndOnlyToAnActiveWarehouseOfTheBranch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "whsowner", "whs-terms");
        UUID branch = branch(owner, "MAIN");
        UUID other = branch(owner, "SECOND");
        UUID godown = warehouse(owner, branch, "GDN", "Godown");
        UUID shelf = warehouse(owner, branch, "SHF", "Display shelf");
        UUID elsewhere = warehouse(owner, other, "ELS", "Other branch godown");

        // A branch with no setting yet: version 0, no defaults, the active warehouses counted.
        call(get(SETTINGS), owner).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.branchId=='" + branch + "')].version").value(0))
                .andExpect(jsonPath("$[?(@.branchId=='" + branch + "')].activeWarehouses").value(2));
        assertThat(defaults(owner, branch).defaultInWarehouseId()).isNull();

        save(owner, branch, 0, godown, shelf).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.defaultInWarehouseId").value(godown.toString()));
        assertThat(count(owner, "select count(*) from branch_warehouse_setting")).isEqualTo(1);
        // The row exists now, so the next change is version 0 -> 1 on the stored row.
        save(owner, branch, 0, shelf, shelf).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(defaults(owner, branch).defaultInWarehouseId()).isEqualTo(shelf);

        // Stale version, missing If-Match, another branch's warehouse and an unknown id are refused.
        save(owner, branch, 0, godown, shelf).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(put(SETTINGS + "/" + branch).header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body(godown, shelf)))
                .andExpect(status().isPreconditionRequired());
        save(owner, branch, 1, elsewhere, shelf).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_DEFAULT_WAREHOUSE_INVALID"));
        save(owner, branch, 1, UUID.randomUUID(), null).andExpect(status().isBadRequest());
        save(owner, UUID.randomUUID(), 0, null, null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));

        // A default can't be made inactive; once it is no longer the default it can.
        deactivate(owner, shelf, branch, "SHF", "Display shelf", 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_WAREHOUSE_IS_BRANCH_DEFAULT"));
        save(owner, branch, 1, godown, null).andExpect(status().isOk()).andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.defaultOutWarehouseId").doesNotExist());
        deactivate(owner, shelf, branch, "SHF", "Display shelf", 0).andExpect(status().isOk());
        // An inactive warehouse is no longer a valid default.
        save(owner, branch, 2, shelf, null).andExpect(status().isBadRequest());

        // Unchanged save keeps the version; one audit entry per real change.
        save(owner, branch, 2, godown, null).andExpect(status().isOk()).andExpect(header().string("ETag", "\"2\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'WAREHOUSE_SETTING'")).isEqualTo(3);
    }

    @Test
    void anotherBusinessSeesNothingAndChangesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "whstenanta", "whs-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "whstenantb", "whs-terms");
        UUID branchA = branch(a, "MAIN");
        UUID branchB = branch(b, "MAIN");
        UUID godown = warehouse(a, branchA, "GDN", "Godown");
        UUID godownB = warehouse(b, branchB, "GDN", "Godown");
        save(a, branchA, 0, godown, null).andExpect(status().isOk());

        call(get(SETTINGS), b).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].branchId").value(branchB.toString()))
                .andExpect(jsonPath("$[0].defaultInWarehouseId").doesNotExist());
        save(b, branchA, 0, godownB, null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));
        // A's warehouse can't be B's default either.
        save(b, branchB, 0, godown, null).andExpect(status().isBadRequest());
        assertThat(defaults(b, branchA).defaultInWarehouseId()).isNull();
        assertThat(defaults(a, branchA).defaultInWarehouseId()).isEqualTo(godown);
    }

    @Test
    void signedOutIsRefused() throws Exception {
        mvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
        mvc.perform(put(SETTINGS + "/" + UUID.randomUUID()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    private UUID branch(SignedUp who, String code) {
        UUID branch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.query("select id from company where tenant_id = ? limit 1",
                    rs -> rs.next() ? rs.getObject(1, UUID.class) : null, who.tenantId());
            if (company == null) {
                company = Uuids.v7();
                jdbc.update("""
                        insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                             state_code, created_at, updated_at)
                        values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001',
                                'Chennai', '33', now(), now())""", company, who.tenantId());
            }
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, who.tenantId(), company, "Shop " + code, code, "MAIN".equals(code));
            return null;
        });
        return branch;
    }

    private UUID warehouse(SignedUp who, UUID branch, String code, String name) throws Exception {
        String json = call(post(WAREHOUSES).contentType(MediaType.APPLICATION_JSON).content(
                "{\"branchId\":\"%s\",\"code\":\"%s\",\"name\":\"%s\",\"coldRoom\":false,\"active\":true}"
                        .formatted(branch, code, name)), who).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.id"));
    }

    private ResultActions deactivate(SignedUp who, UUID id, UUID branch, String code, String name, long version)
            throws Exception {
        return call(put(WAREHOUSES + "/" + id).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(
                        "{\"branchId\":\"%s\",\"code\":\"%s\",\"name\":\"%s\",\"coldRoom\":false,\"active\":false}"
                                .formatted(branch, code, name)), who);
    }

    private static String body(UUID in, UUID out) {
        return "{\"defaultInWarehouseId\":%s,\"defaultOutWarehouseId\":%s}".formatted(
                in == null ? "null" : "\"" + in + "\"", out == null ? "null" : "\"" + out + "\"");
    }

    private ResultActions save(SignedUp who, UUID branch, long version, UUID in, UUID out) throws Exception {
        return call(put(SETTINGS + "/" + branch).header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content(body(in, out)), who);
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
            SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    /** The facade reads under RLS; the test thread has no business, so run it as the signed-up one. */
    private com.setupsworks.marunthagam.modules.tenancy.api.WarehouseDirectory.BranchDefaults defaults(SignedUp who, UUID branch) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> directory.branchDefaults(who.tenantId(), branch));
    }
}
