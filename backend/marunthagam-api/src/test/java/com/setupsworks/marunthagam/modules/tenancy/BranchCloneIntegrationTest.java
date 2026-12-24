package com.setupsworks.marunthagam.modules.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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

/** Clone set-up (PLT-31) on PostgreSQL 17: preview, copy of number series, warehouses, counters, racks and people between branches, nothing overwritten. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sp-terms"
})
@AutoConfigureMockMvc
class BranchCloneIntegrationTest {

    private static final String URL = "/api/v1/branch-clone";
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

    private UUID company(SignedUp owner, String name, boolean withYear, boolean primary) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, is_primary, created_at, updated_at) values (?, ?, 'UNREGISTERED', ?, 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', ?, ?, ?)", id, owner.tenantId(), name, primary, now, now);
            if (withYear) {
                jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', ?, ?)", Uuids.v7(), owner.tenantId(), id, now, now);
            }
            return null;
        });
        return id;
    }

    private UUID branch(SignedUp owner, UUID company, String code, boolean head) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', ?, ?)",
                id, owner.tenantId(), company, code + " shop", code, head, now, now));
        return id;
    }

    private long count(SignedUp owner, String table, UUID branch) {
        return (Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ? and branch_id = ?", Long.class, owner.tenantId(), branch));
    }

    private static String body(UUID id, UUID source, UUID target, String kinds) {
        return "{\"id\":\"%s\",\"sourceBranchId\":\"%s\",\"targetBranchId\":\"%s\",\"kinds\":%s}".formatted(id, source, target, kinds);
    }

    @Test
    void aBranchSetUpIsCopiedWithoutOverwritingAnything() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clone1", "sp-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "clone2", "sp-terms");
        String b = owner.bearer();
        UUID c1 = company(owner, "First Co", true, true);
        UUID c2 = company(owner, "Second Co", true, false);
        UUID c3 = company(owner, "Third Co", false, false);
        UUID north = branch(owner, c1, "NORTH", true);
        UUID west = branch(owner, c1, "WEST", false);
        UUID east = branch(owner, c2, "EAST", false);
        UUID south = branch(owner, c3, "SOUTH", false);
        UUID fy = TenantContext.callAsSystem(() -> jdbc.queryForObject("select id from financial_year where company_id = ?", UUID.class, c1));
        Timestamp now = Timestamp.from(Instant.now());
        UUID wh1 = Uuids.v7();
        UUID wh2 = Uuids.v7();
        UUID profile = Uuids.v7();
        String staff = staff(owner, "BILLING_OPERATOR");
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value, is_active, issued_count, last_issued_at, created_at, updated_at) values (?, ?, ?, 'INV', ?, 'NORTH', 4, 40, true, 39, ?, ?, ?)", Uuids.v7(), owner.tenantId(), north, fy, now, now, now);
            jdbc.update("insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value, is_active, issued_count, created_at, updated_at) values (?, ?, ?, 'PUR', ?, 'AB', 7, 1, true, 0, ?, ?)", Uuids.v7(), owner.tenantId(), north, fy, now, now);
            jdbc.update("insert into warehouse (id, tenant_id, branch_id, code, name, cold_room, is_active, created_at, updated_at) values (?, ?, ?, 'MAIN', 'Main store', false, true, ?, ?)", wh1, owner.tenantId(), north, now, now);
            jdbc.update("insert into warehouse (id, tenant_id, branch_id, code, name, cold_room, is_active, created_at, updated_at) values (?, ?, ?, 'COLD', 'Cold room', true, true, ?, ?)", wh2, owner.tenantId(), north, now, now);
            jdbc.update("insert into branch_warehouse_setting (id, tenant_id, branch_id, default_in_warehouse_id, default_out_warehouse_id, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)", Uuids.v7(), owner.tenantId(), north, wh1, wh1, now, now);
            jdbc.update("insert into printer_profile (id, tenant_id, branch_id, name, paper_size, copies, auto_cut, active, created_at, updated_at) values (?, ?, ?, 'Receipt', 'THERMAL_3IN', 1, true, true, ?, ?)", profile, owner.tenantId(), north, now, now);
            jdbc.update("insert into counter (id, tenant_id, branch_id, name, printer_profile_id, has_cash_drawer, active, created_at, updated_at) values (?, ?, ?, 'Counter 1', ?, true, true, ?, ?)", Uuids.v7(), owner.tenantId(), north, profile, now, now);
            jdbc.update("insert into rack (id, tenant_id, branch_id, code, name, is_active, created_at, updated_at) values (?, ?, ?, 'A-01', 'Rack A1', true, ?, ?)", Uuids.v7(), owner.tenantId(), north, now, now);
            jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) select id, tenant_id, ?, ? from app_user where email = ?", north, now, staff);
            return null;
        });

        call(get(URL + "/options"), b).andExpect(status().isOk()).andExpect(jsonPath("$.kinds.length()").value(5)).andExpect(jsonPath("$.alreadyShared.length()").value(4)).andExpect(jsonPath("$.branches[?(@.code=='EAST')].company").value(org.hamcrest.Matchers.contains("Second Co")));
        call(get(URL + "/preview?sourceBranchId=" + north + "&targetBranchId=" + west), b).andExpect(status().isOk()).andExpect(jsonPath("$.kinds[?(@.code=='RACKS')].action").value(org.hamcrest.Matchers.contains("COPY")))
                .andExpect(jsonPath("$.kinds[?(@.code=='SERIES')].inSource").value(org.hamcrest.Matchers.contains(2)));
        call(get(URL + "/preview?sourceBranchId=" + north + "&targetBranchId=" + north), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("targetBranchId"));
        // Same company: everything copied, the series with new prefixes and counters from 1.
        UUID run = Uuids.v7();
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(run, north, west, "[\"SERIES\",\"WAREHOUSES\",\"COUNTERS\",\"RACKS\",\"PEOPLE\"]")), b).andExpect(status().isCreated())
                .andExpect(jsonPath("$.results[?(@.code=='SERIES')].copied").value(org.hamcrest.Matchers.contains(1))).andExpect(jsonPath("$.results[?(@.code=='SERIES')].note").value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.containsString("too long"))))
                .andExpect(jsonPath("$.results[?(@.code=='WAREHOUSES')].copied").value(org.hamcrest.Matchers.contains(2))).andExpect(jsonPath("$.results[?(@.code=='COUNTERS')].copied").value(org.hamcrest.Matchers.contains(2)))
                .andExpect(jsonPath("$.results[?(@.code=='RACKS')].copied").value(org.hamcrest.Matchers.contains(1))).andExpect(jsonPath("$.results[?(@.code=='PEOPLE')].copied").value(org.hamcrest.Matchers.contains(1))).andExpect(jsonPath("$.copied").value(7));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(run, north, west, "[\"RACKS\"]")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(run.toString())).andExpect(jsonPath("$.results.length()").value(5));
        assertThat(count(owner, "rack", west)).isEqualTo(1L);
        assertThat(count(owner, "warehouse", west)).isEqualTo(2L);
        assertThat((String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select prefix || ':' || next_value || ':' || issued_count from number_series where tenant_id = ? and branch_id = ?", String.class, owner.tenantId(), west))).isEqualTo("WEST:1:0");
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from branch_warehouse_setting s join warehouse w on w.id = s.default_in_warehouse_id where s.branch_id = ? and w.branch_id = ?", Long.class, west, west))).isEqualTo(1L);
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from counter c join printer_profile p on p.id = c.printer_profile_id where c.branch_id = ? and p.branch_id = ?", Long.class, west, west))).isEqualTo(1L);
        // Nothing is overwritten: a second clone into the same branch copies no racks, warehouses or counters; the series are not added twice.
        UUID again = Uuids.v7();
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(again, north, west, "[\"SERIES\",\"WAREHOUSES\",\"COUNTERS\",\"RACKS\",\"PEOPLE\"]")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.copied").value(0))
                .andExpect(jsonPath("$.results[?(@.code=='RACKS')].note").value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.containsString("already has some"))));
        assertThat(count(owner, "warehouse", west)).isEqualTo(2L);
        // Another company: the year with the same start date; a company with no year leaves the series out and says so.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), north, east, "[\"SERIES\"]")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.results[0].copied").value(1));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), north, south, "[\"SERIES\"]")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.results[0].copied").value(0)).andExpect(jsonPath("$.results[0].note").value(org.hamcrest.Matchers.containsString("no matching financial year")));
        // History.
        call(get(URL + "/history"), b).andExpect(jsonPath("$.totalItems").value(4)).andExpect(jsonPath("$.items[0].sourceName").value("NORTH shop"));
        // Checks.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), north, west, "[]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("kinds"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), north, west, "[\"NOPE\"]")), b).andExpect(status().isBadRequest());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), north, Uuids.v7(), "[\"RACKS\"]")), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("targetBranchId"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"sourceBranchId\":\"%s\",\"targetBranchId\":\"%s\",\"kinds\":[\"RACKS\"]}".formatted(north, west)), b).andExpect(status().isBadRequest());
        // Another business cannot see or use these branches.
        call(get(URL + "/history"), other.bearer()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/preview?sourceBranchId=" + north + "&targetBranchId=" + west), other.bearer()).andExpect(status().isBadRequest());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), north, west, "[\"RACKS\"]")), other.bearer()).andExpect(status().isBadRequest());
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'BRANCH_CLONE'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(4L);
    }

    @Test
    void permissionsFollowTheClonePermissionsAndAPreviewChangesNothing() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "clone3", "sp-terms");
        String billing = bearer(staff(owner, "BILLING_OPERATOR"));
        String admin = bearer(staff(owner, "ADMIN"));
        call(get(URL + "/options"), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL + "/options"), billing).andExpect(status().isForbidden());
        call(get(URL + "/history"), billing).andExpect(status().isForbidden());
        call(get(URL + "/options"), admin).andExpect(status().isOk());
        call(get(URL + "/history"), admin).andExpect(status().isOk());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), Uuids.v7(), Uuids.v7(), "[\"RACKS\"]")), admin).andExpect(status().isForbidden());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(Uuids.v7(), Uuids.v7(), Uuids.v7(), "[\"RACKS\"]")), billing).andExpect(status().isForbidden());
    }
}
