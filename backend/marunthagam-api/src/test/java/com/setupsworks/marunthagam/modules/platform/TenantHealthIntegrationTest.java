package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Tenant health (/api/v1/admin/health, PLT-40) on PostgreSQL 17: every area against real rows (devices, import jobs,
 * the e-invoice and e-way queues, the plan, the backups), the status rules, the permission, the fix buttons and another
 * business. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=health-terms"
})
@AutoConfigureMockMvc
class TenantHealthIntegrationTest {

    private static final String URL = "/api/v1/admin/health";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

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

    private record World(SignedUp owner, UUID company, UUID branch, UUID fy, UUID customer, UUID item) {
    }

    @Test
    void everyAreaFollowsItsOwnRows() throws Exception {
        World w = world("health-a");
        SignedUp o = w.owner();

        // A new business: nothing to sync, nothing failed, e-invoicing off, nothing queued; the plan and backup answer.
        ResultActions fresh = health(o).andExpect(status().isOk())
                .andExpect(jsonPath("$.checks.length()").value(6))
                .andExpect(jsonPath("$.checks[0].code").value("DEVICE_SYNC"))
                .andExpect(jsonPath("$.checks[1].code").value("FAILED_JOBS"))
                .andExpect(jsonPath("$.checks[2].code").value("EINVOICE_QUEUE"))
                .andExpect(jsonPath("$.checks[3].code").value("EWAY_QUEUE"))
                .andExpect(jsonPath("$.checks[4].code").value("LICENCE"))
                .andExpect(jsonPath("$.checks[5].code").value("BACKUP"));
        assertThat(statusOf(fresh, "DEVICE_SYNC")).isEqualTo("NOT_APPLICABLE");
        assertThat(statusOf(fresh, "FAILED_JOBS")).isEqualTo("OK");
        assertThat(statusOf(fresh, "EINVOICE_QUEUE")).isEqualTo("NOT_APPLICABLE");
        assertThat(statusOf(fresh, "EWAY_QUEUE")).isEqualTo("OK");

        // Device sync lag: a device silent past the warn limit is amber, past the critical limit red; a fresh one is fine.
        UUID late = device(w, "Counter 1", Instant.now().minus(30, ChronoUnit.HOURS));
        device(w, "Counter 2", Instant.now().minus(1, ChronoUnit.HOURS));
        assertThat(str(o, "DEVICE_SYNC", "status")).isEqualTo("WARNING");
        assertThat(num(o, "DEVICE_SYNC", "count")).isEqualTo(1);
        assertThat(str(o, "DEVICE_SYNC", "items[0].label")).isEqualTo("Counter 1 · Main shop");
        assertThat(str(o, "DEVICE_SYNC", "fix.path")).isEqualTo("/admin/devices");
        as(o, () -> jdbc.update("update device set last_sync_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(100, ChronoUnit.HOURS)), late));
        assertThat(str(o, "DEVICE_SYNC", "status")).isEqualTo("CRITICAL");
        // A retired device is not watched.
        as(o, () -> jdbc.update("update device set status = 'RETIRED' where id = ?", late));
        assertThat(str(o, "DEVICE_SYNC", "status")).isEqualTo("OK");

        // Failed jobs: counted for the window; one that was run again to the end is mended; an old one is not counted.
        UUID file = file(o);
        UUID failed = job(o, file, "FAILED", Instant.now().minus(2, ChronoUnit.DAYS), null);
        job(o, file, "FAILED", Instant.now().minus(20, ChronoUnit.DAYS), null);
        assertThat(str(o, "FAILED_JOBS", "status")).isEqualTo("WARNING");
        assertThat(num(o, "FAILED_JOBS", "count")).isEqualTo(1);
        assertThat(str(o, "FAILED_JOBS", "fix.path")).isEqualTo("/admin/imports");
        job(o, file, "COMPLETED", Instant.now().minus(1, ChronoUnit.DAYS), failed);
        assertThat(str(o, "FAILED_JOBS", "status")).isEqualTo("OK");

        // E-invoice queue: only when e-invoicing is on; waits are counted from posting.
        UUID retailer = party(o, "Ravi Stores", "33ABCDE1234F1Z7");
        UUID walkIn = party(o, "Walk-in Stores", null);
        invoice(w, "WS-1", retailer, Instant.now().minus(80, ChronoUnit.HOURS));
        invoice(w, "WS-2", walkIn, Instant.now().minus(200, ChronoUnit.HOURS));
        assertThat(str(o, "EINVOICE_QUEUE", "status")).isEqualTo("NOT_APPLICABLE");
        as(o, () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'einvoice.enabled', 'true', now())",
                o.tenantId()));
        assertThat(str(o, "EINVOICE_QUEUE", "status")).isEqualTo("CRITICAL");
        assertThat(num(o, "EINVOICE_QUEUE", "count")).isEqualTo(1);
        assertThat(str(o, "EINVOICE_QUEUE", "items[0].label")).isEqualTo("WS-1 · Ravi Stores");
        assertThat(str(o, "EINVOICE_QUEUE", "fix.path")).isEqualTo("/gst/e-invoices");
        as(o, () -> jdbc.update("update sales_invoice set einvoice_irn = ?, einvoice_signed_qr = 'QR' where doc_no = 'WS-1'",
                "a".repeat(64)));
        assertThat(str(o, "EINVOICE_QUEUE", "status")).isEqualTo("OK");

        // E-way bill queue: prepared and not generated yet.
        UUID inv = invoice(w, "WS-3", retailer, Instant.now().minus(2, ChronoUnit.HOURS));
        as(o, () -> jdbc.update("""
                insert into eway_bill (id, tenant_id, branch_id, invoice_id, status, doc_no, doc_date, consignment_value,
                                       transport_mode, vehicle_no, distance_km, created_at, updated_at)
                values (?, ?, ?, ?, 'PREPARED', 'WS-3', ?, 80000, 'ROAD', 'TN09AB1234', 250, ?, now())""",
                Uuids.v7(), o.tenantId(), w.branch(), inv, Date.valueOf(LocalDate.now(IST)),
                Timestamp.from(Instant.now().minus(30, ChronoUnit.HOURS))));
        assertThat(str(o, "EWAY_QUEUE", "status")).isEqualTo("WARNING");
        assertThat(num(o, "EWAY_QUEUE", "count")).isEqualTo(1);
        assertThat(str(o, "EWAY_QUEUE", "fix.path")).isEqualTo("/gst/eway-bills");

        // Licence: far from the end is fine; near the end amber; ended and past the grace days red.
        setPlanEnd(o, LocalDate.now(IST).plusDays(200), 0);
        assertThat(str(o, "LICENCE", "status")).isEqualTo("OK");
        setPlanEnd(o, LocalDate.now(IST).plusDays(5), 0);
        assertThat(str(o, "LICENCE", "status")).isEqualTo("WARNING");
        assertThat(str(o, "LICENCE", "fix.path")).isEqualTo("/admin/subscription");
        setPlanEnd(o, LocalDate.now(IST).minusDays(3), 10);
        assertThat(str(o, "LICENCE", "status")).isEqualTo("CRITICAL");
        assertThat(str(o, "LICENCE", "detail")).contains("grace days are left");
        setPlanEnd(o, LocalDate.now(IST).minusDays(30), 10);
        assertThat(str(o, "LICENCE", "detail")).contains("grace days are over");

        // Backups (platform data, one answer for everybody): none recorded, fresh, stale, very stale, newest failed.
        backups();
        assertThat(str(o, "BACKUP", "status")).isEqualTo("WARNING");
        backup("SUCCEEDED", 2, true);
        assertThat(str(o, "BACKUP", "status")).isEqualTo("OK");
        assertThat(check(o, "BACKUP", "fix")).isNull();
        backups();
        backup("SUCCEEDED", 40, false);
        assertThat(str(o, "BACKUP", "status")).isEqualTo("WARNING");
        backups();
        backup("SUCCEEDED", 80, false);
        assertThat(str(o, "BACKUP", "status")).isEqualTo("CRITICAL");
        backups();
        backup("SUCCEEDED", 20, true);
        backup("FAILED", 1, false);
        assertThat(str(o, "BACKUP", "status")).isEqualTo("CRITICAL");
        assertThat(str(o, "BACKUP", "detail")).contains("newest backup failed");
        backups();

        // The overall status is the worst of the checks.
        health(o).andExpect(jsonPath("$.overall").value("CRITICAL"));
    }

    @Test
    void theDatabaseRefusesAnInconsistentBackupRow() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAsSystem(() -> jdbc.update(
                "insert into backup_run (status, started_at, finished_at) values ('MAYBE', now(), now())")))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAsSystem(() -> jdbc.update(
                "insert into backup_run (status, started_at, finished_at, size_bytes) values ('FAILED', now(), now(), 10)")))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAsSystem(() -> jdbc.update(
                "insert into backup_run (status, started_at, finished_at) values ('SUCCEEDED', now(), now() - interval '1 hour')")))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void permissionsDecideWhoSeesThePageAndWhichFixesAreOffered() throws Exception {
        World w = world("health-perm");
        SignedUp o = w.owner();
        setPlanEnd(o, LocalDate.now(IST).plusDays(2), 0);
        device(w, "Counter 1", Instant.now().minus(30, ChronoUnit.HOURS));

        // A cashier has no health permission; nobody signed out is let in.
        mvc.perform(get(URL).header("Authorization", staffBearer(o, "BILLING_OPERATOR"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());

        // The owner gets every fix; a branch manager sees the same numbers, with a fix only for pages they may open.
        assertThat(str(o, "DEVICE_SYNC", "fix.path")).isEqualTo("/admin/devices");
        assertThat(str(o, "LICENCE", "fix.path")).isEqualTo("/admin/subscription");
        String manager = staffBearer(o, "BRANCH_MANAGER");
        String json = mvc.perform(get(URL).header("Authorization", manager)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<java.util.List<String>>read(json, "$.checks[?(@.code=='DEVICE_SYNC')].status")).containsExactly("WARNING");
        assertThat(JsonPath.<java.util.List<String>>read(json, "$.checks[?(@.code=='DEVICE_SYNC')].fix.path")).containsExactly("/admin/devices");
        assertThat(JsonPath.<java.util.List<Object>>read(json, "$.checks[?(@.code=='LICENCE')].fix")).hasSize(1).containsOnlyNulls();
        assertThat(JsonPath.<java.util.List<String>>read(json, "$.checks[?(@.code=='LICENCE')].hint")).hasSize(1).doesNotContainNull();
    }

    @Test
    void anotherBusinessSeesNoneOfThisBusinessesData() throws Exception {
        World a = world("health-iso-a");
        World b = world("health-iso-b");
        SignedUp oa = a.owner();
        SignedUp ob = b.owner();
        device(a, "Counter A", Instant.now().minus(100, ChronoUnit.HOURS));
        UUID file = file(oa);
        job(oa, file, "FAILED", Instant.now().minus(1, ChronoUnit.DAYS), null);
        as(oa, () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'einvoice.enabled', 'true', now())",
                oa.tenantId()));
        invoice(a, "WA-1", party(oa, "Ravi Stores", "33ABCDE1234F1Z7"), Instant.now().minus(100, ChronoUnit.HOURS));

        assertThat(num(oa, "DEVICE_SYNC", "count")).isEqualTo(1);
        assertThat(num(oa, "FAILED_JOBS", "count")).isEqualTo(1);
        assertThat(num(oa, "EINVOICE_QUEUE", "count")).isEqualTo(1);

        // Business B has the same page and none of it: not applicable, no failures, e-invoicing off, nothing queued.
        ResultActions res = health(ob).andExpect(status().isOk());
        assertThat(statusOf(res, "DEVICE_SYNC")).isEqualTo("NOT_APPLICABLE");
        assertThat(statusOf(res, "FAILED_JOBS")).isEqualTo("OK");
        assertThat(statusOf(res, "EINVOICE_QUEUE")).isEqualTo("NOT_APPLICABLE");
        assertThat(num(ob, "DEVICE_SYNC", "count")).isEqualTo(0);
        assertThat(check(ob, "FAILED_JOBS", "items")).isEqualTo(java.util.List.of());
        // Even with e-invoicing on for B, A's waiting invoice is not B's.
        as(ob, () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, 'einvoice.enabled', 'true', now())",
                ob.tenantId()));
        assertThat(str(ob, "EINVOICE_QUEUE", "status")).isEqualTo("OK");
        assertThat(num(ob, "EINVOICE_QUEUE", "count")).isEqualTo(0);
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions health(SignedUp who) throws Exception {
        return mvc.perform(get(URL).header("Authorization", who.bearer()));
    }

    /** One field of one check from a fresh call; null when the field is absent. */
    private Object check(SignedUp who, String code, String field) throws Exception {
        String json = health(who).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        java.util.List<Object> found = JsonPath.read(json, "$.checks[?(@.code=='" + code + "')]." + field);
        return found.isEmpty() ? null : found.get(0);
    }

    private String str(SignedUp who, String code, String field) throws Exception {
        return (String) check(who, code, field);
    }

    private long num(SignedUp who, String code, String field) throws Exception {
        return ((Number) check(who, code, field)).longValue();
    }

    private static String statusOf(ResultActions res, String code) throws Exception {
        String json = res.andReturn().getResponse().getContentAsString();
        return JsonPath.<java.util.List<String>>read(json, "$.checks[?(@.code=='" + code + "')].status").get(0);
    }

    private <T> T as(SignedUp who, Supplier<T> c) {
        return TenantContext.callAs(who.tenantId(), who.userId(), c);
    }

    private World world(String slug) throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, slug, "health-terms");
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID item = Uuids.v7();
        LocalDate today = LocalDate.now(IST);
        as(o, () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())""", company, o.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""", branch, o.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", fy, o.tenantId(), company, Date.valueOf(today.minusDays(200)),
                    Date.valueOf(today.plusDays(160)), Date.valueOf(today.minusDays(200)));
            jdbc.update("insert into item (id, tenant_id, name, hsn_code, is_active, created_at, updated_at) values (?, ?, 'Paracetamol 500', '3004', true, now(), now())", item, o.tenantId());
            return null;
        });
        return new World(o, company, branch, fy, null, item);
    }

    private UUID party(SignedUp o, String name, String gstin) {
        UUID id = Uuids.v7();
        as(o, () -> jdbc.update("insert into party (id, tenant_id, party_type, name, gstin, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', ?, ?, true, now(), now())",
                id, o.tenantId(), name, gstin));
        return id;
    }

    private UUID device(World w, String name, Instant lastSync) {
        UUID id = Uuids.v7();
        as(w.owner(), () -> jdbc.update("""
                insert into device (id, tenant_id, branch_id, name, status, last_sync_at, created_at, updated_at)
                values (?, ?, ?, ?, 'ACTIVE', ?, now() - interval '200 hours', now())""", id, w.owner().tenantId(),
                w.branch(), name, Timestamp.from(lastSync)));
        return id;
    }

    private UUID file(SignedUp o) {
        UUID id = UUID.randomUUID();
        as(o, () -> jdbc.update("""
                insert into stored_file (id, tenant_id, purpose, original_name, content_type, size_bytes, sha256, content, created_at, updated_at)
                values (?, ?, 'IMPORT', 'f.csv', 'text/csv', 3, ?, ?, now(), now())""", id, o.tenantId(), "a".repeat(64),
                "a,b".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return id;
    }

    private UUID job(SignedUp o, UUID file, String status, Instant finishedAt, UUID rerunOf) {
        UUID id = UUID.randomUUID();
        as(o, () -> jdbc.update("""
                insert into import_job (id, tenant_id, type, status, file_id, original_name, rerun_of, started_at, finished_at, message, created_at, updated_at)
                values (?, ?, 'items', ?, ?, 'f.csv', ?, ?, ?, 'The file could not be read.', ?, ?)""", id, o.tenantId(), status,
                file, rerunOf, Timestamp.from(finishedAt.minusSeconds(5)), Timestamp.from(finishedAt),
                Timestamp.from(finishedAt.minusSeconds(10)), Timestamp.from(finishedAt)));
        return id;
    }

    private UUID invoice(World w, String docNo, UUID party, Instant postedAt) {
        UUID id = Uuids.v7();
        String name = as(w.owner(), () -> jdbc.queryForObject("select name from party where id = ?", String.class, party));
        as(w.owner(), () -> {
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type, party_id, customer_name, status, taxable_total, cgst_total, sgst_total, grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, 'WHOLESALE', ?, ?, 'POSTED', 80000, 0, 0, 80000, ?, now(), now())""",
                    id, w.owner().tenantId(), w.branch(), w.company(), w.fy(), docNo, Date.valueOf(LocalDate.now(IST).minusDays(1)),
                    party, name, Timestamp.from(postedAt));
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate, gst_rate, taxable, cgst, sgst, line_total, created_at, updated_at)
                    values (?, ?, ?, ?, 1, ?, 'Paracetamol 500', 10, 8000, 12, 80000, 0, 0, 80000, now(), now())""",
                    Uuids.v7(), w.owner().tenantId(), w.branch(), id, w.item());
            return null;
        });
        return id;
    }

    /** A business starts with no plan row, so the first call gives it one (on a plan made for this test). Written as the system: a business may only read its own plan (RLS). */
    private void setPlanEnd(SignedUp o, LocalDate ends, int graceDays) {
        UUID plan = TenantContext.callAsSystem(() -> {
            jdbc.update("""
                    insert into plan (id, code, name, edition, duration_months, grace_days, list_price, valid_from, created_at, updated_at)
                    values (?, 'HEALTH_TEST', 'Health test', 'BOTH', 12, 0, 0, current_date, now(), now())
                    on conflict (code) do nothing""", Uuids.v7());
            return jdbc.queryForObject("select id from plan where code = 'HEALTH_TEST'", UUID.class);
        });
        TenantContext.runAsSystem(() -> {
            jdbc.update("""
                    insert into tenant_subscription (id, tenant_id, plan_id, plan_code, plan_name, edition, grace_days, is_trial,
                                                     starts_on, ends_on, created_at, updated_at)
                    values (?, ?, ?, 'HEALTH_TEST', 'Health test', 'BOTH', ?, false, ?, ?, now(), now())
                    on conflict (tenant_id) do update set grace_days = excluded.grace_days, starts_on = excluded.starts_on,
                                                          ends_on = excluded.ends_on""",
                    Uuids.v7(), o.tenantId(), plan, graceDays, Date.valueOf(ends.minusDays(365)), Date.valueOf(ends));
        });
    }

    private void backups() {
        TenantContext.runAsSystem(() -> jdbc.update("delete from backup_run"));
    }

    private void backup(String status, int hoursAgo, boolean uploaded) {
        Instant finished = Instant.now().minus(hoursAgo, ChronoUnit.HOURS);
        TenantContext.runAsSystem(() -> jdbc.update("""
                insert into backup_run (status, started_at, finished_at, uploaded, message)
                values (?, ?, ?, ?, ?)""", status, Timestamp.from(finished.minusSeconds(60)), Timestamp.from(finished), uploaded,
                "FAILED".equals(status) ? "The backup stopped with an error." : null));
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
