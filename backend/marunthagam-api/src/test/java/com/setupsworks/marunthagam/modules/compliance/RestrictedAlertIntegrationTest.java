package com.setupsworks.marunthagam.modules.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.compliance.api.RestrictedSaleAlerts;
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
 * Restricted medicine alerts (/compliance/alerts, CMP-09) on PostgreSQL 17: restricted medicines only, "not confirmed"
 * until the pharmacy records a rule, recorded rules, the banned match, filters, paging limits, the single-medicine check,
 * permissions and cross-tenant isolation on every path. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class RestrictedAlertIntegrationTest {

    private static final String URL = "/api/v1/compliance/restricted-alerts";
    private static final String BANNED_URL = "/api/v1/compliance/banned-drugs";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    RestrictedSaleAlerts saleAlerts;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void onlyRestrictedMedicinesAndNothingIsConfirmedByDefault() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "alertdefault", "items-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.summary.restrictedMedicines").value(0));
        UUID otcFlag = item(owner, "Test Beta Syrup", "OTC", true, true);
        UUID schedH = item(owner, "Test Alpha Tablet", "H", null, true);
        UUID noSchedule = item(owner, "Test Gamma Drops", null, true, true);
        item(owner, "Test Plain Tonic", "OTC", null, true); // not restricted
        item(owner, "Test Unflagged", null, null, true); // not restricted
        item(owner, "Test Retired Tablet", "H", null, false); // inactive: not listed

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.totalPages").value(1))
                // Schedule list order (OTC, then H), unscheduled last.
                .andExpect(jsonPath("$.items[0].itemId").value(otcFlag.toString()))
                .andExpect(jsonPath("$.items[1].itemId").value(schedH.toString()))
                .andExpect(jsonPath("$.items[2].itemId").value(noSchedule.toString()))
                .andExpect(jsonPath("$.items[1].scheduleCode").value("H"))
                .andExpect(jsonPath("$.items[1].scheduleLabel").value("Schedule H"))
                .andExpect(jsonPath("$.items[1].warnings.length()").value(3))
                .andExpect(jsonPath("$.items[1].warnings[0].key").value("PRESCRIPTION_REQUIRED"))
                .andExpect(jsonPath("$.items[1].warnings[0].status").value("NOT_CONFIRMED"))
                .andExpect(jsonPath("$.items[1].warnings[1].key").value("REGISTER_REQUIRED"))
                .andExpect(jsonPath("$.items[1].warnings[1].status").value("NOT_CONFIRMED"))
                .andExpect(jsonPath("$.items[1].warnings[2].key").value("RETENTION"))
                .andExpect(jsonPath("$.items[1].warnings[2].status").value("NOT_CONFIRMED"))
                .andExpect(jsonPath("$.items[1].banned").isEmpty())
                .andExpect(jsonPath("$.items[1].source").isEmpty())
                // The medicine's own prescription flag is a recorded choice.
                .andExpect(jsonPath("$.items[2].rxRequired").value(true))
                .andExpect(jsonPath("$.items[2].warnings[0].status").value("REQUIRED"))
                .andExpect(jsonPath("$.items[2].warnings[1].status").value("NOT_CONFIRMED"))
                .andExpect(jsonPath("$.summary.restrictedMedicines").value(3))
                .andExpect(jsonPath("$.summary.withBannedMatch").value(0))
                .andExpect(jsonPath("$.summary.withUnconfirmedRules").value(3));

        call(get(URL + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ADVISORY"))
                .andExpect(jsonPath("$.schedules[?(@.code == 'H')].status").value("NOT_CONFIRMED"))
                .andExpect(jsonPath("$.schedules[?(@.code == 'X')].label").value("Schedule X"))
                .andExpect(jsonPath("$.limits.minSearchLength").value(2))
                .andExpect(jsonPath("$.limits.defaultPageSize").value(25))
                .andExpect(jsonPath("$.limits.maxPageSize").value(100));
    }

    @Test
    void recordedRulesBecomeWarningsAndStepsOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "alertrules", "items-terms");
        UUID tablet = item(owner, "Test Alpha Tablet", "H", null, true);
        UUID other = item(owner, "Test Omega Capsule", "X", null, true);
        // Test values the pharmacy "recorded": prescription yes, register no, keep 2 years.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into schedule_rule (tenant_id, schedule_code, rx_required, register_required, retention_years, source,
                                           created_at, updated_at)
                values (?, 'H', true, false, 2, 'Test source note', now(), now())""", owner.tenantId()));

        call(get(URL + "?schedule=h"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(tablet.toString()))
                .andExpect(jsonPath("$.items[0].warnings[0].status").value("REQUIRED"))
                .andExpect(jsonPath("$.items[0].warnings[1].status").value("NOT_REQUIRED"))
                .andExpect(jsonPath("$.items[0].warnings[2].status").value("REQUIRED"))
                .andExpect(jsonPath("$.items[0].warnings[2].years").value(2))
                .andExpect(jsonPath("$.items[0].warnings[2].text").value("Keep the records for 2 years."))
                .andExpect(jsonPath("$.items[0].source").value("Test source note"))
                // The summary is the whole list: Schedule H is fully recorded now, Schedule X is not.
                .andExpect(jsonPath("$.summary.restrictedMedicines").value(2))
                .andExpect(jsonPath("$.summary.withUnconfirmedRules").value(1));
        call(get(URL + "?schedule=X"), owner).andExpect(jsonPath("$.items[0].itemId").value(other.toString()))
                .andExpect(jsonPath("$.items[0].warnings[0].status").value("NOT_CONFIRMED"));
        call(get(URL + "/options"), owner).andExpect(jsonPath("$.schedules[?(@.code == 'H')].status").value("RECORDED"));

        // Only the prescription step recorded: partly recorded.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into schedule_rule (tenant_id, schedule_code, rx_required, created_at, updated_at)
                values (?, 'X', false, now(), now())""", owner.tenantId()));
        call(get(URL + "/options"), owner).andExpect(jsonPath("$.schedules[?(@.code == 'X')].status").value("PARTLY_RECORDED"));
        // A medicine flagged "prescription required" keeps that even if the rule says no.
        call(get(URL + "?schedule=X"), owner).andExpect(jsonPath("$.items[0].warnings[0].status").value("NOT_REQUIRED"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update item set rx_required = true where id = ?", other));
        call(get(URL + "?schedule=X"), owner).andExpect(jsonPath("$.items[0].warnings[0].status").value("REQUIRED"));
    }

    @Test
    void bannedMatchFiltersAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "alertban", "items-terms");
        UUID alpha = item(owner, "Test Alpha Tablet", "H", null, true);
        item(owner, "Test Beta Tablet", "H", null, true);
        item(owner, "Test Gamma Tablet", "H1", null, true);
        UUID ban = id(postJson(owner, BANNED_URL, entry("BANNED", "Test Alpha ban", alpha, null, "GSR 1(E)", TODAY.minusDays(3)))
                .andExpect(status().isCreated()));

        call(get(URL + "?onlyBanned=true"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemId").value(alpha.toString()))
                .andExpect(jsonPath("$.items[0].banned.active").value(true))
                .andExpect(jsonPath("$.items[0].banned.kind").value("BANNED"))
                .andExpect(jsonPath("$.items[0].banned.title").value("Test Alpha ban"))
                .andExpect(jsonPath("$.summary.withBannedMatch").value(1))
                .andExpect(jsonPath("$.summary.restrictedMedicines").value(3));
        call(get(URL), owner).andExpect(jsonPath("$.items[1].name").value("Test Beta Tablet"))
                .andExpect(jsonPath("$.items[1].banned").isEmpty());
        call(get(URL + "?q=BETA"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Test Beta Tablet"));
        call(get(URL + "?schedule=H1"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?schedule=H&onlyBanned=true&q=gamma"), owner).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
        // Paging: schedule then name.
        call(get(URL + "?size=2&page=0"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.items[1].name").value("Test Beta Tablet"));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Test Gamma Tablet"));
        call(get(URL + "?size=100"), owner).andExpect(status().isOk());

        // A lifted entry no longer matches.
        mvc.perform(post(BANNED_URL + "/" + ban + "/lift").header("Authorization", owner.bearer()).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"liftedOn\":\"%s\",\"note\":\"Test lift\"}".formatted(TODAY))).andExpect(status().isOk());
        call(get(URL + "?onlyBanned=true"), owner).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.summary.withBannedMatch").value(0));

        // The single-medicine check.
        postJson(owner, BANNED_URL, entry("RECALLED", "Test Alpha recall", alpha, "B-1", "R 2", TODAY))
                .andExpect(status().isCreated());
        call(get(URL + "/check?itemId=" + alpha), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ADVISORY")).andExpect(jsonPath("$.itemId").value(alpha.toString()))
                .andExpect(jsonPath("$.alert.restricted").value(true))
                .andExpect(jsonPath("$.alert.banned.kind").value("RECALLED"))
                .andExpect(jsonPath("$.alert.banned.batchNo").value("B-1"))
                .andExpect(jsonPath("$.alert.warnings.length()").value(3));
        UUID plain = item(owner, "Test Plain Tonic", "OTC", null, true);
        call(get(URL + "/check?itemId=" + plain), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.alert.restricted").value(false)).andExpect(jsonPath("$.alert.warnings.length()").value(0));
        call(get(URL + "/check?itemId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_ALERT_ITEM_NOT_FOUND"));
    }

    @Test
    void ceilingPriceInForceAndTheBillingFacade() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "alertceil", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "alertceilb", "items-terms");
        UUID capped = item(a, "Test Capped Tablet", "H", null, true);
        UUID later = item(a, "Test Later Tablet", "H", null, true);
        UUID ended = item(a, "Test Ended Tablet", "H", null, true);
        UUID plain = item(a, "Test Plain Tonic", "OTC", null, true);
        ceiling(a, capped, "12.5", TODAY.minusDays(10), null, "S.O. 1 (E) TEST");
        ceiling(a, later, "9", TODAY.plusDays(5), null, "S.O. 2 (E) TEST");
        ceiling(a, ended, "7", TODAY.minusDays(30), TODAY.minusDays(1), "S.O. 3 (E) TEST");
        ceiling(a, plain, "3", TODAY.minusDays(3), null, "S.O. 4 (E) TEST");

        // Only the entry in force today shows; one not started or already ended does not.
        call(get(URL + "?q=capped"), a).andExpect(jsonPath("$.items[0].ceiling.ceilingPrice").value("12.5000"))
                .andExpect(jsonPath("$.items[0].ceiling.notificationNo").value("S.O. 1 (E) TEST"))
                .andExpect(jsonPath("$.items[0].ceiling.validFrom").value(TODAY.minusDays(10).toString()));
        call(get(URL + "?q=later"), a).andExpect(jsonPath("$.items[0].ceiling").isEmpty());
        call(get(URL + "?q=ended"), a).andExpect(jsonPath("$.items[0].ceiling").isEmpty());
        call(get(URL + "/check?itemId=" + capped), a).andExpect(jsonPath("$.alert.ceiling.ceilingPrice").value("12.5000"));
        // Another business never sees it, even by id.
        call(get(URL + "/check?itemId=" + capped), b).andExpect(status().isNotFound());

        // The billing facade: no permission of its own, the token's tenant only, steps / ceiling / banned in one call.
        var alerts = TenantContext.callAs(a.tenantId(), a.userId(),
                () -> saleAlerts.forItems(java.util.List.of(capped, plain, capped, UUID.randomUUID())));
        org.assertj.core.api.Assertions.assertThat(alerts).hasSize(2);
        org.assertj.core.api.Assertions.assertThat(alerts.get(0).itemId()).isEqualTo(capped);
        org.assertj.core.api.Assertions.assertThat(alerts.get(0).restricted()).isTrue();
        org.assertj.core.api.Assertions.assertThat(alerts.get(0).steps()).hasSize(3);
        org.assertj.core.api.Assertions.assertThat(alerts.get(0).steps().get(0).status())
                .isEqualTo(RestrictedSaleAlerts.Status.NOT_CONFIRMED);
        org.assertj.core.api.Assertions.assertThat(alerts.get(0).ceiling().ceilingPrice()).isEqualTo("12.5000");
        org.assertj.core.api.Assertions.assertThat(alerts.get(1).restricted()).isFalse();
        org.assertj.core.api.Assertions.assertThat(alerts.get(1).steps()).isEmpty();
        var other = TenantContext.callAs(b.tenantId(), b.userId(), () -> saleAlerts.forItems(java.util.List.of(capped)));
        org.assertj.core.api.Assertions.assertThat(other).isEmpty();
        org.assertj.core.api.Assertions.assertThat(TenantContext.callAs(a.tenantId(), a.userId(),
                () -> saleAlerts.forItems(java.util.List.of()))).isEmpty();
    }

    @Test
    void validationErrors() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "alertvalid", "items-terms");
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_ALERT_SEARCH_TOO_SHORT")).andExpect(jsonPath("$.field").value("q"));
        call(get(URL + "?schedule=ZZ"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_ALERT_SCHEDULE_INVALID"))
                .andExpect(jsonPath("$.field").value("schedule"));
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED")).andExpect(jsonPath("$.field").value("size"));
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?onlyBanned=maybe"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/check"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/check?itemId=nope"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "alertsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "alertsb", "items-terms");
        UUID itemA = item(a, "Test A Tablet", "H", null, true);
        postJson(a, BANNED_URL, entry("BANNED", "Test A ban", itemA, null, "G 1", TODAY)).andExpect(status().isCreated());

        // Another business sees none of it on any path.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.summary.restrictedMedicines").value(0))
                .andExpect(jsonPath("$.summary.withBannedMatch").value(0));
        call(get(URL + "?onlyBanned=true"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=tablet"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/check?itemId=" + itemA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_ALERT_ITEM_NOT_FOUND"));
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));
        // The other business's own rules never leak either.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into schedule_rule (tenant_id, schedule_code, rx_required, created_at, updated_at)
                values (?, 'H', true, now(), now())""", a.tenantId()));
        call(get(URL + "/options"), b).andExpect(jsonPath("$.schedules[?(@.code == 'H')].status").value("NOT_CONFIRMED"));

        for (String role : new String[] { "PHARMACIST", "BRANCH_MANAGER" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(URL + "/options").header("Authorization", bearer)).andExpect(status().isOk());
            mvc.perform(get(URL + "/check?itemId=" + itemA).header("Authorization", bearer)).andExpect(status().isOk());
        }
        for (String role : new String[] { "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/check?itemId=" + itemA).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/options")).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/check?itemId=" + itemA)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private static String entry(String kind, String title, UUID itemId, String batchNo, String ref, LocalDate notified) {
        return "{\"kind\":\"%s\",\"title\":\"%s\",\"itemId\":\"%s\",%s\"referenceNo\":\"%s\",\"notifiedOn\":\"%s\"}"
                .formatted(kind, title, itemId, batchNo == null ? "" : "\"batchNo\":\"" + batchNo + "\",", ref, notified);
    }

    private void ceiling(SignedUp who, UUID itemId, String price, LocalDate from, LocalDate to, String notificationNo) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into compliance_ceiling_price (id, tenant_id, item_id, ceiling_price, valid_from, valid_to,
                                                      notification_no, notification_date, created_at, updated_at)
                values (?, ?, ?, ?::numeric, ?, ?, ?, ?, now(), now())""", Uuids.v7(), who.tenantId(), itemId, price,
                java.sql.Date.valueOf(from), to == null ? null : java.sql.Date.valueOf(to), notificationNo,
                java.sql.Date.valueOf(from.minusDays(1))));
    }

    private UUID item(SignedUp who, String name, String schedule, Boolean rx, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, schedule, rx_required, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, schedule, rx, active));
        return id;
    }

    private static UUID id(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String url, String json) throws Exception {
        return call(post(url).contentType(MediaType.APPLICATION_JSON).content(json), who);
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
