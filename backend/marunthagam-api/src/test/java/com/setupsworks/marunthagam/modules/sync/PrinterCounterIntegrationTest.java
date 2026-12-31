package com.setupsworks.marunthagam.modules.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * Printer profiles and counters (/api/v1/sync/printer-profiles, /api/v1/sync/counters, the device counter
 * assignment, DSK-03) on PostgreSQL 17: validation, If-Match, uniqueness, same-branch rules, in-use refusals, audit,
 * the database constraints, permission and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=printer-terms"
})
@AutoConfigureMockMvc
class PrinterCounterIntegrationTest {

    private static final String PROFILES = "/api/v1/sync/printer-profiles";
    private static final String COUNTERS = "/api/v1/sync/counters";
    private static final String DEVICES = "/api/v1/sync/devices";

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

    record Branches(UUID main, UUID second) {
    }

    @Test
    void optionsAndPrinterProfileLifecycle() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ppowner", "printer-terms");
        Branches b = seedBranches(owner);

        call(get(DEVICES + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.maxCopies").value(5))
                .andExpect(jsonPath("$.paperSizes[?(@.code == 'A4')].label").value("A4"))
                .andExpect(jsonPath("$.branches.length()").value(2));
        call(get(PROFILES), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        String res = postJson(PROFILES, owner, profile(b.main(), "  Receipt  ", "THERMAL_3IN", 2, true))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Receipt")).andExpect(jsonPath("$.paperSizeLabel").value("Thermal 3 inch"))
                .andExpect(jsonPath("$.copies").value(2)).andExpect(jsonPath("$.autoCut").value(true))
                .andExpect(jsonPath("$.active").value(true)).andExpect(jsonPath("$.branchName").value("Main shop"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PRINTER_PROFILE'")).isEqualTo(1);

        postJson(PROFILES, owner, profile(b.main(), "receipt", "A4", 1, false)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_NAME_TAKEN")).andExpect(jsonPath("$.field").value("name"));
        postJson(PROFILES, owner, profile(b.second(), "Receipt", "A4", 1, false)).andExpect(status().isCreated());

        // Field errors, one code each.
        postJson(PROFILES, owner, profile(b.main(), "   ", "A4", 1, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(PROFILES, owner, profile(b.main(), "x".repeat(61), "A4", 1, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(PROFILES, owner, profile(b.main(), "a\\u0007b", "A4", 1, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(PROFILES, owner, profile(b.main(), "Odd", "A4", 0, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(PROFILES, owner, profile(b.main(), "Odd", "A4", 6, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_COPIES_INVALID")).andExpect(jsonPath("$.field").value("copies"));
        postJson(PROFILES, owner, profile(b.main(), "Odd", "A3", 1, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PAPER_SIZE_INVALID")).andExpect(jsonPath("$.field").value("paperSize"));
        postJson(PROFILES, owner, "{\"branchId\":\"%s\",\"name\":\"Odd\",\"copies\":1,\"autoCut\":false}".formatted(b.main()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(PROFILES, owner, profile(UUID.randomUUID(), "Ghost", "A4", 1, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_BRANCH_INVALID"));

        // Update: If-Match is required, stale is a conflict, unchanged keeps version and audit.
        call(put(PROFILES + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(profileUpdate("Receipt", "A4", 1, false, true)), owner).andExpect(status().isPreconditionRequired());
        putJson(PROFILES, owner, id, 0, profileUpdate("Receipt", "A4", 3, false, true)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.paperSize").value("A4"))
                .andExpect(jsonPath("$.copies").value(3));
        putJson(PROFILES, owner, id, 0, profileUpdate("Receipt", "A4", 4, false, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(PROFILES, owner, id, 1, profileUpdate("Receipt", "A4", 3, false, true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PRINTER_PROFILE'")).isEqualTo(3);
        putJson(PROFILES, owner, id, 1, profileUpdate("Receipt", "A3", 3, false, true)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PAPER_SIZE_INVALID"));
        putJson(PROFILES, owner, UUID.randomUUID(), 0, profileUpdate("X", "A4", 1, false, true))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_NOT_FOUND"));

        // Inactive frees the name; reactivating while another active profile has it is refused.
        putJson(PROFILES, owner, id, 1, profileUpdate("Receipt", "A4", 3, false, false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PRINTER_PROFILE' and action = 'DEACTIVATE'"))
                .isEqualTo(1);
        postJson(PROFILES, owner, profile(b.main(), "RECEIPT", "A5", 1, false)).andExpect(status().isCreated());
        putJson(PROFILES, owner, id, 2, profileUpdate("Receipt", "A4", 3, false, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_NAME_TAKEN"));

        // List: filters, order by name, paging.
        call(get(PROFILES + "?branchId=" + b.main()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(PROFILES + "?branchId=" + b.main() + "&active=true"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].paperSize").value("A5"));
        call(get(PROFILES + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(PROFILES + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.totalPages").value(3));
        call(get(PROFILES + "?size=0"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void counterRulesAndDeviceAssignment() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ctowner", "printer-terms");
        Branches b = seedBranches(owner);
        UUID profileMain = id(postJson(PROFILES, owner, profile(b.main(), "Receipt", "THERMAL_3IN", 1, true)));
        UUID profileSecond = id(postJson(PROFILES, owner, profile(b.second(), "Receipt", "A4", 1, false)));

        // Create: name trimmed, profile optional, drawer flag, audit.
        String res = postJson(COUNTERS, owner, counter(b.main(), "  Counter 1 ", profileMain, true))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Counter 1")).andExpect(jsonPath("$.printerProfileName").value("Receipt"))
                .andExpect(jsonPath("$.hasCashDrawer").value(true)).andReturn().getResponse().getContentAsString();
        UUID c1 = UUID.fromString(JsonPath.read(res, "$.id"));
        postJson(COUNTERS, owner, counter(b.main(), "Counter 2", null, false)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.printerProfileId").doesNotExist());
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COUNTER'")).isEqualTo(2);
        postJson(COUNTERS, owner, counter(b.main(), "counter 1", null, false)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_NAME_TAKEN"));
        postJson(COUNTERS, owner, counter(b.main(), "  ", null, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(COUNTERS, owner, counter(UUID.randomUUID(), "Ghost", null, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_BRANCH_INVALID"));
        // The profile of another branch (or one that doesn't exist) is not allowed.
        postJson(COUNTERS, owner, counter(b.main(), "Counter 3", profileSecond, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_INVALID")).andExpect(jsonPath("$.field").value("printerProfileId"));
        postJson(COUNTERS, owner, counter(b.main(), "Counter 3", UUID.randomUUID(), false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_INVALID"));

        // A profile with an active counter can't be made inactive.
        putJson(PROFILES, owner, profileMain, 0, profileUpdate("Receipt", "THERMAL_3IN", 1, true, false))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_IN_USE"));

        // Devices: assign, show in the list, errors.
        UUID d1 = id(postJson(DEVICES, owner, "{\"branchId\":\"%s\",\"name\":\"PC 1\"}".formatted(b.main())));
        UUID dSecond = id(postJson(DEVICES, owner, "{\"branchId\":\"%s\",\"name\":\"PC 2\"}".formatted(b.second())));
        UUID cSecond = id(postJson(COUNTERS, owner, counter(b.second(), "Counter A", null, false)));
        call(put(DEVICES + "/" + d1 + "/counter").contentType(MediaType.APPLICATION_JSON).content(assign(c1)), owner)
                .andExpect(status().isPreconditionRequired());
        putJson(DEVICES + "/", owner, d1, "/counter", 0, assign(c1)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.counterId").value(c1.toString()))
                .andExpect(jsonPath("$.counterName").value("Counter 1"));
        putJson(DEVICES + "/", owner, d1, "/counter", 0, assign(c1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(DEVICES + "/", owner, d1, "/counter", 1, assign(c1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1)); // unchanged
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'DEVICE' and summary like 'Assigned%'"))
                .isEqualTo(1);
        call(get(DEVICES), owner).andExpect(jsonPath("$.items[?(@.name == 'PC 1')].counterName").value("Counter 1"));
        putJson(DEVICES + "/", owner, dSecond, "/counter", 0, assign(c1)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_BRANCH_MISMATCH"));
        putJson(DEVICES + "/", owner, d1, "/counter", 1, assign(UUID.randomUUID())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_INVALID"));
        putJson(DEVICES + "/", owner, UUID.randomUUID(), "/counter", 0, assign(c1)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_NOT_FOUND"));

        // A counter with an active device can't be made inactive; free it first.
        putJson(COUNTERS, owner, c1, 0, counterUpdate("Counter 1", profileMain, true, false)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_IN_USE"));
        putJson(DEVICES + "/", owner, d1, "/counter", 1, "{\"counterId\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.counterId").doesNotExist()).andExpect(jsonPath("$.version").value(2));
        putJson(COUNTERS, owner, c1, 0, counterUpdate("Counter 1", profileMain, true, false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COUNTER' and action = 'DEACTIVATE'"))
                .isEqualTo(1);
        // An inactive counter can't take a device, nor be reactivated onto an inactive profile (profile stays active here).
        putJson(DEVICES + "/", owner, d1, "/counter", 2, assign(c1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_INACTIVE"));

        // Profile free now (counter inactive): it can go inactive; then the counter can't come back on it.
        putJson(PROFILES, owner, profileMain, 0, profileUpdate("Receipt", "THERMAL_3IN", 1, true, false)).andExpect(status().isOk());
        putJson(COUNTERS, owner, c1, 1, counterUpdate("Counter 1", profileMain, true, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_PRINTER_INACTIVE"));
        putJson(COUNTERS, owner, c1, 1, counterUpdate("Counter 1", null, true, true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.printerProfileId").doesNotExist());
        postJson(COUNTERS, owner, counter(b.main(), "Counter 4", profileMain, false)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_PRINTER_INACTIVE"));
        // Counter update: stale, 404, name clash, another branch's profile.
        putJson(COUNTERS, owner, c1, 0, counterUpdate("Counter 1", null, true, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(COUNTERS, owner, UUID.randomUUID(), 0, counterUpdate("X", null, true, true)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_NOT_FOUND"));
        putJson(COUNTERS, owner, c1, 2, counterUpdate("counter 2", null, true, true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_NAME_TAKEN"));
        putJson(COUNTERS, owner, c1, 2, counterUpdate("Counter 1", profileSecond, true, true)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_INVALID"));

        // Retiring a device takes it off its counter; a retired device can't be assigned.
        putJson(DEVICES + "/", owner, d1, "/counter", 2, assign(c1)).andExpect(status().isOk());
        putJson(DEVICES, owner, d1, "", 3, "{\"name\":\"PC 1\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.counterId").doesNotExist());
        putJson(DEVICES + "/", owner, d1, "/counter", 4, assign(c1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_RETIRED"));
        putJson(COUNTERS, owner, cSecond, 0, counterUpdate("Counter A", null, false, true)).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasCashDrawer").value(false)).andExpect(jsonPath("$.version").value(0)); // unchanged

        // List: filters and paging.
        call(get(COUNTERS + "?branchId=" + b.main()), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(COUNTERS + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(COUNTERS + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void counterPosColumnsAreConfigurableVersionedAndTenantScoped() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "poscolumns", "printer-terms");
        Branches branches = seedBranches(owner);
        String create = counter(branches.main(), "Counter POS", null, false)
                .replace("}", ",\"visibleLineColumns\":[\"MRP\",\"GST\"]}");
        String response = postJson(COUNTERS, owner, create).andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibleLineColumns.length()").value(2))
                .andExpect(jsonPath("$.visibleLineColumns[0]").value("MRP"))
                .andExpect(jsonPath("$.visibleLineColumns[1]").value("GST"))
                .andReturn().getResponse().getContentAsString();
        UUID counterId = UUID.fromString(JsonPath.read(response, "$.id"));

        String updated = counterUpdate("Counter POS", null, false, true)
                .replace("}", ",\"visibleLineColumns\":[\"HSN\",\"SCHEDULE\"]}");
        putJson(COUNTERS, owner, counterId, 0, updated).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.visibleLineColumns.length()").value(2))
                .andExpect(jsonPath("$.visibleLineColumns[0]").value("HSN"))
                .andExpect(jsonPath("$.visibleLineColumns[1]").value("SCHEDULE"));
        putJson(COUNTERS, owner, counterId, 1, counterUpdate("Counter POS", null, false, true)
                .replace("}", ",\"visibleLineColumns\":[\"MRP\",\"MRP\"]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));

        SignedUp other = CrossTenantSupport.signUp(mvc, "poscolumnsother", "printer-terms");
        call(get(COUNTERS), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        putJson(COUNTERS, other, counterId, 1, updated).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_NOT_FOUND"));

        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update counter set visible_line_columns = 128 where id = ?", counterId)))
                        .isInstanceOf(Exception.class);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COUNTER'")).isEqualTo(2);
    }

    @Test
    void theDatabaseHoldsTheRulesToo() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "dbowner", "printer-terms");
        Branches b = seedBranches(owner);
        SignedUp other = CrossTenantSupport.signUp(mvc, "dbother", "printer-terms");
        Branches ob = seedBranches(other);
        String insertProfile = """
                insert into printer_profile (id, tenant_id, branch_id, name, paper_size, copies, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, now(), now())""";
        // Padded name, control character, unknown paper size, copies 0 and 21, a branch of another tenant.
        for (Object[] row : new Object[][] {{" Pad", "A4", 1, b.main()}, {"a\u0007b", "A4", 1, b.main()},
                {"Fine", "A3", 1, b.main()}, {"Fine", "A4", 0, b.main()}, {"Fine", "A4", 21, b.main()},
                {"Fine", "A4", 1, ob.main()}}) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                    insertProfile, Uuids.v7(), owner.tenantId(), row[3], row[0], row[1], row[2])))
                    .as(String.valueOf(row[0]) + row[1] + row[2]).isInstanceOf(Exception.class);
        }
        UUID profile = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(insertProfile, profile,
                owner.tenantId(), b.main(), "Till", "A4", 1));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                insertProfile, Uuids.v7(), owner.tenantId(), b.main(), "TILL", "A4", 1))).isInstanceOf(Exception.class);

        String insertCounter = """
                insert into counter (id, tenant_id, branch_id, name, printer_profile_id, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""";
        // A profile of another branch of the same tenant, a duplicate active name, a bad name.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                insertCounter, Uuids.v7(), owner.tenantId(), b.second(), "C", profile))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                insertCounter, Uuids.v7(), owner.tenantId(), b.main(), " C", null))).isInstanceOf(Exception.class);
        UUID counter = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(insertCounter, counter,
                owner.tenantId(), b.main(), "Till 1", profile));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                insertCounter, Uuids.v7(), owner.tenantId(), b.main(), "till 1", null))).isInstanceOf(Exception.class);
        // A device may only point at a counter of its own branch.
        UUID device = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into device (id, tenant_id, branch_id, name, created_at, updated_at)
                values (?, ?, ?, 'PC', now(), now())""", device, owner.tenantId(), b.second()));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("update device set counter_id = ? where id = ?", counter, device)))
                .isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ppa", "printer-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ppb", "printer-terms");
        Branches branchesA = seedBranches(a);
        Branches branchesB = seedBranches(b);
        UUID profileA = id(postJson(PROFILES, a, profile(branchesA.main(), "Receipt", "A4", 1, false)));
        UUID counterA = id(postJson(COUNTERS, a, counter(branchesA.main(), "Counter 1", profileA, false)));
        UUID deviceA = id(postJson(DEVICES, a, "{\"branchId\":\"%s\",\"name\":\"PC 1\"}".formatted(branchesA.main())));

        // Another business sees none of it, can't change it and can't link to it; it may reuse the names.
        call(get(PROFILES), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(COUNTERS), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(PROFILES + "?branchId=" + branchesA.main()), b).andExpect(jsonPath("$.totalItems").value(0));
        putJson(PROFILES, b, profileA, 0, profileUpdate("HACK", "A4", 1, false, true)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_NOT_FOUND"));
        putJson(COUNTERS, b, counterA, 0, counterUpdate("HACK", null, false, true)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_NOT_FOUND"));
        putJson(DEVICES + "/", b, deviceA, "/counter", 0, "{\"counterId\":null}").andExpect(status().isNotFound());
        postJson(PROFILES, b, profile(branchesA.main(), "Receipt", "A4", 1, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_BRANCH_INVALID"));
        postJson(COUNTERS, b, counter(branchesA.main(), "Counter 9", null, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_BRANCH_INVALID"));
        postJson(COUNTERS, b, counter(branchesB.main(), "Counter 9", profileA, false)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_PRINTER_PROFILE_INVALID"));
        UUID deviceB = id(postJson(DEVICES, b, "{\"branchId\":\"%s\",\"name\":\"PC B\"}".formatted(branchesB.main())));
        putJson(DEVICES + "/", b, deviceB, "/counter", 0, assign(counterA)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_COUNTER_INVALID"));
        postJson(PROFILES, b, profile(branchesB.main(), "Receipt", "A4", 1, false)).andExpect(status().isCreated());
        postJson(COUNTERS, b, counter(branchesB.main(), "Counter 1", null, false)).andExpect(status().isCreated());
        call(get(PROFILES), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(COUNTERS), a).andExpect(jsonPath("$.totalItems").value(1));
        assertThat(count(b, "select count(*) from printer_profile")).isEqualTo(1); // RLS: B's connection sees its own
        assertThat(count(b, "select count(*) from counter")).isEqualTo(1);

        // No device permission: 403 everywhere; a branch manager may manage.
        String clerk = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(PROFILES).header("Authorization", clerk)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(COUNTERS).header("Authorization", clerk)).andExpect(status().isOk());
        mvc.perform(post(PROFILES).header("Authorization", clerk).contentType(MediaType.APPLICATION_JSON)
                .content(profile(branchesA.main(), "Nope", "A4", 1, false))).andExpect(status().isForbidden());
        mvc.perform(post(COUNTERS).header("Authorization", clerk).contentType(MediaType.APPLICATION_JSON)
                .content(counter(branchesA.main(), "Nope", null, false))).andExpect(status().isForbidden());
        mvc.perform(put(PROFILES + "/" + profileA).header("Authorization", clerk).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(profileUpdate("Nope", "A4", 1, false, true)))
                .andExpect(status().isForbidden());
        mvc.perform(put(COUNTERS + "/" + counterA).header("Authorization", clerk).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(counterUpdate("Nope", null, false, true)))
                .andExpect(status().isForbidden());
        mvc.perform(put(DEVICES + "/" + deviceA + "/counter").header("Authorization", clerk).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(assign(counterA))).andExpect(status().isForbidden());
        String manager = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(post(COUNTERS).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                .content(counter(branchesA.second(), "Counter 2", null, false))).andExpect(status().isCreated());
        mvc.perform(get(PROFILES).header("Authorization", manager)).andExpect(status().isOk());
        call(get(COUNTERS), null).andExpect(status().isUnauthorized());
        call(get(PROFILES), null).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ helpers

    private static String profile(UUID branch, String name, String paper, int copies, boolean autoCut) {
        return "{\"branchId\":\"%s\",\"name\":\"%s\",\"paperSize\":\"%s\",\"copies\":%d,\"autoCut\":%s}"
                .formatted(branch, name, paper, copies, autoCut);
    }

    private static String profileUpdate(String name, String paper, int copies, boolean autoCut, boolean active) {
        return "{\"name\":\"%s\",\"paperSize\":\"%s\",\"copies\":%d,\"autoCut\":%s,\"active\":%s}"
                .formatted(name, paper, copies, autoCut, active);
    }

    private static String counter(UUID branch, String name, UUID profile, boolean drawer) {
        return "{\"branchId\":\"%s\",\"name\":\"%s\",\"printerProfileId\":%s,\"hasCashDrawer\":%s}".formatted(branch,
                name, profile == null ? "null" : "\"" + profile + "\"", drawer);
    }

    private static String counterUpdate(String name, UUID profile, boolean drawer, boolean active) {
        return "{\"name\":\"%s\",\"printerProfileId\":%s,\"hasCashDrawer\":%s,\"active\":%s}".formatted(name,
                profile == null ? "null" : "\"" + profile + "\"", drawer, active);
    }

    private static String assign(UUID counter) {
        return "{\"counterId\":\"%s\"}".formatted(counter);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(who == null ? req : req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(String url, SignedUp who, String json) throws Exception {
        return call(post(url).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(String url, SignedUp who, UUID id, long version, String json) throws Exception {
        return putJson(url, who, id, "", version, json);
    }

    /** {@code url + id + suffix}; a url ending in "/" already has its slash. */
    private ResultActions putJson(String url, SignedUp who, UUID id, String suffix, long version, String json)
            throws Exception {
        String path = url.endsWith("/") ? url + id + suffix : url + "/" + id + suffix;
        return call(put(path).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private static UUID id(ResultActions created) throws Exception {
        return UUID.fromString(JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id"));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private Branches seedBranches(SignedUp who) {
        UUID company = Uuids.v7();
        Branches branches = new Branches(Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            branch(who, company, branches.main(), "Main shop", "MAIN", true);
            branch(who, company, branches.second(), "Second shop", "SECOND", false);
            return null;
        });
        return branches;
    }

    private void branch(SignedUp who, UUID company, UUID id, String name, String code, boolean head) {
        jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, name, code, head);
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
