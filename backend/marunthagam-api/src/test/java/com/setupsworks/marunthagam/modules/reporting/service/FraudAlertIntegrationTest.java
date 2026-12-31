package com.setupsworks.marunthagam.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Insider-fraud detection (SEC-05) on PostgreSQL 17: the rules over real billing and cash-shift rows, one alert per rule, person and day, thresholds and hours as configuration, cases with notes, permissions and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=fr-terms"
})
@AutoConfigureMockMvc
class FraudAlertIntegrationTest {

    private static final String URL = "/api/v1/fraud-alerts";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private FraudDetectionJob job;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    private Books books(SignedUp who) {
        Books b = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", b.company(), who.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", b.branch(), who.tenantId(), b.company());
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())", b.fy(), who.tenantId(), b.company());
            return null;
        });
        return b;
    }

    private UUID person(SignedUp owner, String name) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), UUID.randomUUID() + "@staff.test", passwordEncoder.encode("staff-pass-12345"), name, Set.of("BILLING_OPERATOR"), Instant.now())).getId());
    }

    private void bill(SignedUp who, Books b, String docNo, String status, UUID by, Instant at) {
        boolean cancelled = status.equals("CANCELLED");
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, customer_name, status, gross_total, discount_total, taxable_total, cgst_total, sgst_total, round_off, grand_total, posted_at,
                    cancelled_at, cancel_reason, created_by, updated_by, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, current_date, 'Walk-in', ?, 0, 0, 0, 0, 0, 0, 0, ?, ?, ?, ?, ?, now(), now())""",
                Uuids.v7(), who.tenantId(), b.branch(), b.company(), b.fy(), docNo, status, Timestamp.from(at), cancelled ? Timestamp.from(at) : null, cancelled ? "Customer changed mind" : null, by, by));
    }

    private void shortShift(SignedUp who, Books b, UUID by, String variance, Instant closedAt, boolean open) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into cash_shift (id, tenant_id, branch_id, status, opened_at, opened_by, opening_float, closed_at, closed_by, bills_count, sales_total, expected_cash, counted_cash, variance, close_note, created_at, updated_at)
                values (?, ?, ?, 'CLOSED', ?, ?, 0, ?, ?, 0, 0, 1000, ?::numeric + 1000, ?::numeric, 'Short at the drawer', now(), now())""",
                Uuids.v7(), who.tenantId(), b.branch(), Timestamp.from(closedAt.minusSeconds(3600)), by, Timestamp.from(closedAt), by, variance, variance));
    }

    @Test
    void rulesRaiseOneAlertPerPersonAndDayAndCasesAreWorkedWithNotes() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "fraud", "fr-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "fraud2", "fr-terms");
        String b = owner.bearer();
        Books books = books(owner);
        UUID asha = person(owner, "Asha");
        UUID bala = person(owner, "Bala");
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(INDIA);
        Instant lateNight = today.atTime(23, 30).atZone(INDIA).toInstant();

        // The rules: nine, all on, with their starting thresholds.
        call(get(URL + "/rules"), b).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(9)).andExpect(jsonPath("$[?(@.code=='VOID')].threshold").value(org.hamcrest.Matchers.contains("5")))
                .andExpect(jsonPath("$[?(@.code=='AFTER_HOURS')].openHour").value(org.hamcrest.Matchers.contains(8))).andExpect(jsonPath("$[?(@.code=='CASH_SHORTFALL')].unit").value(org.hamcrest.Matchers.contains("AMOUNT")))
                .andExpect(jsonPath("$[0].saved").value(false));

        // Asha cancels 5 bills, posts 3 bills at night and is short at the drawer twice; Bala cancels 4.
        for (int i = 0; i < 5; i++) {
            bill(owner, books, "V-A-" + i, "CANCELLED", asha, now);
        }
        for (int i = 0; i < 4; i++) {
            bill(owner, books, "V-B-" + i, "CANCELLED", bala, now);
        }
        for (int i = 0; i < 3; i++) {
            bill(owner, books, "N-A-" + i, "POSTED", asha, lateNight);
        }
        shortShift(owner, books, asha, "-300", now.minusSeconds(60), false);
        shortShift(owner, books, asha, "-250", now.minusSeconds(30), false);

        call(post(URL + "/run"), b).andExpect(status().isOk()).andExpect(jsonPath("$.rulesChecked").value(9)).andExpect(jsonPath("$.raised").value(3));
        call(post(URL + "/run"), b).andExpect(jsonPath("$.raised").value(0));
        String list = call(get(URL), b).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.openCount").value(3)).andExpect(jsonPath("$.items[?(@.rule=='VOID')].userName").value(org.hamcrest.Matchers.contains("Asha")))
                .andExpect(jsonPath("$.items[?(@.rule=='VOID')].value").value(org.hamcrest.Matchers.contains("5"))).andExpect(jsonPath("$.items[?(@.rule=='CASH_SHORTFALL')].value").value(org.hamcrest.Matchers.contains("550")))
                .andExpect(jsonPath("$.items[?(@.rule=='AFTER_HOURS')].value").value(org.hamcrest.Matchers.contains("3"))).andExpect(jsonPath("$.items[0].canWork").value(true)).andReturn().getResponse().getContentAsString();
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from notification where tenant_id = ? and kind = 'FRAUD_ALERT'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(1L);
        call(get(URL + "?rule=VOID"), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?status=BOGUS"), b).andExpect(status().isBadRequest());

        // Thresholds are configuration: Bala's 4 cancellations are below 5; lowering the rule catches them; switching a rule off stops it.
        call(put(URL + "/rules/VOID").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":\"0\",\"windowDays\":7}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("threshold"));
        call(put(URL + "/rules/VOID").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":\"4\",\"windowDays\":0}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("windowDays"));
        call(put(URL + "/rules/AFTER_HOURS").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":\"3\",\"windowDays\":7,\"openHour\":22,\"closeHour\":8}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("openHour"));
        call(put(URL + "/rules/NOPE").contentType(MediaType.APPLICATION_JSON).content("{\"threshold\":\"4\"}"), b).andExpect(status().isNotFound());
        String saved = call(put(URL + "/rules/VOID").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":\"4\",\"windowDays\":7}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.threshold").value("4")).andExpect(jsonPath("$.saved").value(true)).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(saved, "$.version")).longValue();
        call(put(URL + "/rules/VOID").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":\"4\",\"windowDays\":7}"), b).andExpect(status().isConflict());
        call(put(URL + "/rules/VOID").header("If-Match", "\"" + (version + 3) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"threshold\":\"4\",\"windowDays\":7}"), b).andExpect(status().isConflict());
        call(post(URL + "/run"), b).andExpect(jsonPath("$.raised").value(1));
        call(get(URL + "?rule=VOID"), b).andExpect(jsonPath("$.totalItems").value(2));
        call(put(URL + "/rules/VOID").header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false,\"threshold\":\"1\",\"windowDays\":7}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        call(post(URL + "/run"), b).andExpect(jsonPath("$.rulesChecked").value(8)).andExpect(jsonPath("$.raised").value(0));

        // A case: notes, then reviewing, then confirmed; each move needs a note; final cases don't move.
        String id = JsonPath.<java.util.List<String>>read(list, "$.items[?(@.rule=='CASH_SHORTFALL')].id").get(0);
        call(get(URL + "/" + id), b).andExpect(status().isOk()).andExpect(jsonPath("$.alert.status").value("OPEN")).andExpect(jsonPath("$.notes.length()").value(0)).andExpect(jsonPath("$.alert.detail").value(org.hamcrest.Matchers.containsString("Cash shortfalls")));
        call(post(URL + "/" + id + "/notes").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"ok\"}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("note"));
        call(post(URL + "/" + id + "/notes").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Spoke to Asha; the drawer was short twice.\"}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.notes.length()").value(1));
        String v = JsonPath.read(call(get(URL + "/" + id), b).andReturn().getResponse().getContentAsString(), "$.alert.version").toString();
        call(post(URL + "/" + id + "/status").header("If-Match", "\"" + v + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REVIEWING\",\"note\":\"\"}"), b).andExpect(status().isBadRequest());
        call(post(URL + "/" + id + "/status").header("If-Match", "\"" + v + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"OPEN\",\"note\":\"back\"}"), b).andExpect(status().isBadRequest());
        call(post(URL + "/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REVIEWING\",\"note\":\"Looking into the drawer counts.\"}"), b).andExpect(status().isPreconditionRequired());
        call(post(URL + "/" + id + "/status").header("If-Match", "\"" + (Long.parseLong(v) + 4) + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REVIEWING\",\"note\":\"Looking into the drawer counts.\"}"), b).andExpect(status().isConflict());
        call(post(URL + "/" + id + "/status").header("If-Match", "\"" + v + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REVIEWING\",\"note\":\"Looking into the drawer counts.\"}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.alert.status").value("REVIEWING")).andExpect(jsonPath("$.notes.length()").value(2));
        String v2 = JsonPath.read(call(get(URL + "/" + id), b).andReturn().getResponse().getContentAsString(), "$.alert.version").toString();
        call(post(URL + "/" + id + "/status").header("If-Match", "\"" + v2 + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONFIRMED\",\"note\":\"Counts did not tally; warning given.\"}"), b).andExpect(status().isOk()).andExpect(jsonPath("$.alert.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.alert.decidedBy").isNotEmpty()).andExpect(jsonPath("$.alert.canWork").value(false));
        String v3 = JsonPath.read(call(get(URL + "/" + id), b).andReturn().getResponse().getContentAsString(), "$.alert.version").toString();
        call(post(URL + "/" + id + "/status").header("If-Match", "\"" + v3 + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DISMISSED\",\"note\":\"Changed my mind.\"}"), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FRAUD_CASE_FINAL"));
        call(get(URL + "?status=CONFIRMED"), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL), b).andExpect(jsonPath("$.openCount").value(3));
        // Case notes are never changed or removed.
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> TenantContext.runAsSystem(() -> jdbc.update("delete from fraud_case_note")));

        // The nightly job runs for every business without error and without raising what already exists.
        job.run();
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(4));

        // Another business: nothing of it; its alert ids are 404.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/rules"), other.bearer()).andExpect(jsonPath("$[0].saved").value(false));
        call(get(URL + "/" + id), other.bearer()).andExpect(status().isNotFound());
        call(post(URL + "/" + id + "/notes").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"not mine to note\"}"), other.bearer()).andExpect(status().isNotFound());
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type in ('FRAUD_ALERT', 'FRAUD_RULE')", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(5L);
    }

    @Test
    void ownersWorkCasesAuditorsOnlyRead() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "fraudperm", "fr-terms");
        String manager = bearer(owner, "BRANCH_MANAGER");
        String auditor = bearer(owner, "AUDITOR");
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL), manager).andExpect(status().isForbidden());
        call(get(URL + "/rules"), manager).andExpect(status().isForbidden());
        call(post(URL + "/run"), manager).andExpect(status().isForbidden());
        call(get(URL), auditor).andExpect(status().isOk());
        call(get(URL + "/rules"), auditor).andExpect(status().isOk());
        call(post(URL + "/run"), auditor).andExpect(status().isForbidden());
        call(put(URL + "/rules/VOID").contentType(MediaType.APPLICATION_JSON).content("{\"threshold\":\"3\"}"), auditor).andExpect(status().isForbidden());
        call(post(URL + "/" + UUID.randomUUID() + "/notes").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"some note\"}"), auditor).andExpect(status().isForbidden());
    }

    private String bearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
