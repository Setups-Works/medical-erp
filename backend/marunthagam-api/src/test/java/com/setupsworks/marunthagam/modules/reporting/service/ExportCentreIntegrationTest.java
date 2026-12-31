package com.setupsworks.marunthagam.modules.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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

/** Export centre (RPT-11, ADM-07, SEC-11) on PostgreSQL 17: formats, watermark, approval of restricted data, bulk alert, schedules by email, permissions and no leakage between businesses. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ExportCentreIntegrationTest {

    private static final String URL = "/api/v1/exports";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ExportScheduleJob scheduleJob;
    @MockitoBean
    private EmailSender email;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String create(String bearer, String source, String format, String filters) throws Exception {
        UUID id = UUID.randomUUID();
        String res = call(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"sourceCode\":%s,\"format\":\"%s\",\"filters\":%s}".formatted(id, source == null ? "null" : "\"" + source + "\"", format, filters)), bearer)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(res, "$.id")).isEqualTo(id.toString());
        assertThat((String) JsonPath.read(res, "$.status")).as("status of %s: %s", format, JsonPath.<String>read(res, "$.message")).isNotEqualTo("FAILED");
        return res;
    }

    @Test
    void exportsMakeWatermarkedFilesInEveryFormatAndAreKeptForDownload() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expcentre", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "expcentre2", "items-terms");
        String bearer = owner.bearer();

        call(get(URL + "/options"), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.sources.length()").value(9)).andExpect(jsonPath("$.formats.length()").value(3))
                .andExpect(jsonPath("$.canFull").value(true)).andExpect(jsonPath("$.classes.length()").value(5))
                .andExpect(jsonPath("$.sources[?(@.code=='sales-bills')].dataClass").value("RESTRICTED_HEALTH"));
        call(get(URL + "/fields"), bearer).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.sourceCode=='sales-bills' && @.column=='Doctor')].dataClass").value("RESTRICTED_HEALTH"));

        String csv = create(bearer, "salesman-commission", "CSV", "{\"from\":\"2026-01-01\",\"to\":\"2026-12-31\"}");
        String id = JsonPath.read(csv, "$.id");
        assertThat((String) JsonPath.read(csv, "$.status")).isEqualTo("READY");
        assertThat((String) JsonPath.read(csv, "$.fileName")).startsWith("salesman-commission-").endsWith(".csv");
        byte[] file = call(get(URL + "/" + id + "/file"), bearer).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String text = new String(file, StandardCharsets.UTF_8);
        assertThat(text).contains("Code,Salesman,Commission %").contains("Exported by").contains("class: Restricted: financial");
        // The same call again returns the same job and makes no second file.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":\"salesman-commission\",\"format\":\"CSV\",\"filters\":{}}".formatted(id)), bearer)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        assertThat(sys(() -> jdbc.queryForObject("select count(*) from export_job where id = ?::uuid", Long.class, id))).isEqualTo(1L);

        String xlsx = create(bearer, "salesman-commission", "XLSX", "{}");
        byte[] book = call(get(URL + "/" + JsonPath.read(xlsx, "$.id") + "/file"), bearer).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(book, 0, 2, StandardCharsets.US_ASCII)).isEqualTo("PK");
        String pdf = create(bearer, "salesman-commission", "PDF", "{}");
        byte[] doc = call(get(URL + "/" + JsonPath.read(pdf, "$.id") + "/file"), bearer).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(doc, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        // A master, and the full export (one Excel workbook of everything the person may see).
        assertThat((String) JsonPath.read(create(bearer, "items", "CSV", "{}"), "$.status")).isEqualTo("READY");
        String full = create(bearer, null, "XLSX", "{}");
        assertThat((String) JsonPath.read(full, "$.status")).isEqualTo("READY");
        assertThat((String) JsonPath.read(full, "$.kind")).isEqualTo("FULL");

        // Rules: format, source, filters, dates, id.
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":\"items\",\"format\":\"DOC\"}".formatted(UUID.randomUUID())), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPORT_FORMAT_INVALID"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":\"nope\",\"format\":\"CSV\"}".formatted(UUID.randomUUID())), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPORT_SOURCE_UNKNOWN"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":\"items\",\"format\":\"CSV\",\"filters\":{\"from\":\"2026-01-01\"}}".formatted(UUID.randomUUID())), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPORT_PARAM_INVALID"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":\"sales-bills\",\"format\":\"CSV\",\"filters\":{\"from\":\"2026-07-01\",\"to\":\"2026-06-01\"}}".formatted(UUID.randomUUID())), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":null,\"format\":\"CSV\"}".formatted(UUID.randomUUID())), bearer).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPORT_FORMAT_INVALID"));

        // List: newest first, filter by status, paging.
        call(get(URL + "?size=2"), bearer).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalItems").value(5)).andExpect(jsonPath("$.totalPages").value(3));
        call(get(URL + "?status=FAILED"), bearer).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?status=BOGUS"), bearer).andExpect(status().isBadRequest());

        // Another business sees none of it.
        call(get(URL), other.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/" + id), other.bearer()).andExpect(status().isNotFound());
        call(get(URL + "/" + id + "/file"), other.bearer()).andExpect(status().isNotFound());
        call(post(URL + "/" + id + "/cancel"), other.bearer()).andExpect(status().isNotFound());

        // Every file download and creation is in the audit log.
        assertThat(sys(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'EXPORT_JOB'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(6L);
    }

    @Test
    void restrictedDataWaitsForApprovalAndANonOwnerRunsItOnceApproved() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expapprove", "items-terms");
        String manager = staffBearer(owner, "BRANCH_MANAGER");

        // The owner may export restricted data themselves; a manager needs a second person.
        assertThat((String) JsonPath.read(create(owner.bearer(), "sales-bills", "CSV", "{}"), "$.status")).isEqualTo("READY");
        String asked = create(manager, "sales-bills", "CSV", "{}");
        String id = JsonPath.read(asked, "$.id");
        assertThat((String) JsonPath.read(asked, "$.status")).isEqualTo("PENDING_APPROVAL");
        assertThat((String) JsonPath.read(asked, "$.dataClass")).isEqualTo("RESTRICTED_HEALTH");
        String approvalId = JsonPath.read(asked, "$.approvalId");
        call(post(URL + "/" + id + "/run"), manager).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXPORT_NOT_RUNNABLE"));
        call(get(URL + "/" + id + "/file"), manager).andExpect(status().isConflict());

        // The owner sees it (manage) and approves it through the inbox.
        call(get(URL + "?status=PENDING_APPROVAL"), owner.bearer()).andExpect(jsonPath("$.totalItems").value(1));
        String version = JsonPath.read(call(get("/api/v1/approvals/" + approvalId), owner.bearer()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.version").toString();
        call(post("/api/v1/approvals/" + approvalId + "/approve").header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"ok\"}"), owner.bearer()).andExpect(status().isOk());
        call(get(URL + "/" + id), manager).andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.canRun").value(true));
        // Only the person who asked runs it.
        call(post(URL + "/" + id + "/run"), owner.bearer()).andExpect(status().isForbidden());
        call(post(URL + "/" + id + "/run"), manager).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("READY")).andExpect(jsonPath("$.canDownload").value(true));
        call(get(URL + "/" + id + "/file"), manager).andExpect(status().isOk());
        // Another manager can't see or fetch it; the owner (manage) can.
        String manager2 = staffBearer(owner, "BRANCH_MANAGER");
        call(get(URL + "/" + id + "/file"), manager2).andExpect(status().isNotFound());
        call(get(URL + "/" + id + "/file"), owner.bearer()).andExpect(status().isOk());

        // A refused request ends the job; a waiting one can be cancelled by its owner.
        String second = create(manager, "sales-bills", "XLSX", "{}");
        String secondId = JsonPath.read(second, "$.id");
        String secondApproval = JsonPath.read(second, "$.approvalId");
        String v2 = JsonPath.read(call(get("/api/v1/approvals/" + secondApproval), owner.bearer()).andReturn().getResponse().getContentAsString(), "$.version").toString();
        call(post("/api/v1/approvals/" + secondApproval + "/reject").header("If-Match", "\"" + v2 + "\"").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"not needed\"}"), owner.bearer()).andExpect(status().isOk());
        call(get(URL + "/" + secondId), manager).andExpect(jsonPath("$.status").value("REJECTED"));
        String third = JsonPath.read(create(manager, "sales-bills", "PDF", "{}"), "$.id");
        call(post(URL + "/" + third + "/cancel"), manager).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        call(post(URL + "/" + third + "/cancel"), manager).andExpect(status().isConflict());

        // The business can switch the approval off.
        setting(owner, "reporting.export_approval_enabled", "false");
        assertThat((String) JsonPath.read(create(manager, "sales-bills", "CSV", "{}"), "$.status")).isEqualTo("READY");
    }

    @Test
    void permissionsAndBulkAlert() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expbulk", "items-terms");
        String billing = staffBearer(owner, "BILLING_OPERATOR");
        call(get(URL + "/options"), billing).andExpect(status().isForbidden());
        call(get(URL), billing).andExpect(status().isForbidden());
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":\"items\",\"format\":\"CSV\"}".formatted(UUID.randomUUID())), billing).andExpect(status().isForbidden());
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        // The full export is the owner's.
        String manager = staffBearer(owner, "BRANCH_MANAGER");
        call(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"sourceCode\":null,\"format\":\"XLSX\"}".formatted(UUID.randomUUID())), manager).andExpect(status().isForbidden());

        // One export an hour is a bulk export: the file is flagged and the owner gets a notice.
        setting(owner, "reporting.export_bulk_per_hour", "1");
        String job = create(manager, "manufacturer-sales", "CSV", "{}");
        assertThat((Boolean) JsonPath.read(job, "$.bulk")).as("bulk flag of the job").isTrue();
        assertThat(sys(() -> jdbc.queryForObject("select count(*) from notification where tenant_id = ? and kind = 'BULK_EXPORT'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(1L);
    }

    @Test
    void schedulesEmailTheReportAndPauseWhenTheOwnerLosesPermission() throws Exception {
        when(email.enabled()).thenReturn(true);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expsched", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "expsched2", "items-terms");
        String accountant = staffBearer(owner, "BRANCH_MANAGER");
        UUID id = UUID.randomUUID();
        String body = """
                {"id":"%s","name":"Weekly salesman report","sourceCode":"manufacturer-sales","format":"XLSX","filters":{"q":"ac"},"period":"WEEK","frequency":"WEEKLY","runDay":1,"runHour":7,
                 "recipients":["boss@example.test","Owner@Example.test","boss@example.test"]}""".formatted(id);
        String created = call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body), accountant).andExpect(status().isCreated()).andExpect(jsonPath("$.recipients.length()").value(2))
                .andExpect(jsonPath("$.active").value(true)).andReturn().getResponse().getContentAsString();
        assertThat(Instant.parse(JsonPath.read(created, "$.nextRunAt"))).isAfter(Instant.now());
        call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body), accountant).andExpect(status().isCreated());
        assertThat(sys(() -> jdbc.queryForObject("select count(*) from export_schedule where tenant_id = ?", Long.class, owner.tenantId()))).isEqualTo(1L);

        // Rules: restricted data is never scheduled, a bad address, a bad day, dates are the period's.
        call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body.replace(id.toString(), UUID.randomUUID().toString()).replace("manufacturer-sales", "outstanding-customers").replace("\"q\":\"ac\"", "")), owner.bearer())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EXPORT_SCHEDULE_RESTRICTED"));
        call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body.replace(id.toString(), UUID.randomUUID().toString()).replace("boss@example.test", "nope")), accountant).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("recipients"));
        call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body.replace(id.toString(), UUID.randomUUID().toString()).replace("\"runDay\":1", "\"runDay\":9")), accountant).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("runDay"));
        call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body.replace(id.toString(), UUID.randomUUID().toString()).replace("{\"q\":\"ac\"}", "{\"from\":\"2026-01-01\"}")), accountant).andExpect(status().isBadRequest());
        // A manager may view but not schedule; a stranger's business sees nothing.
        call(post(URL + "/schedules").contentType(MediaType.APPLICATION_JSON).content(body.replace(id.toString(), UUID.randomUUID().toString())), staffBearer(owner, "AUDITOR")).andExpect(status().isForbidden());
        call(get(URL + "/schedules"), other.bearer()).andExpect(jsonPath("$.length()").value(0));
        call(delete(URL + "/schedules/" + id), other.bearer()).andExpect(status().isNotFound());

        // It is due: the job sends it, as the accountant, with the file attached; the run is in the history.
        TenantContext.runAsSystem(() -> jdbc.update("update export_schedule set next_run_at = now() - interval '1 hour' where id = ?", id));
        scheduleJob.run();
        verify(email, atLeastOnce()).send(any(EmailSender.OutgoingEmail.class));
        call(get(URL + "/schedules"), accountant).andExpect(jsonPath("$[0].lastStatus").value("SENT")).andExpect(jsonPath("$[0].mine").value(true));
        call(get(URL), accountant).andExpect(jsonPath("$.items[0].scheduleId").value(id.toString())).andExpect(jsonPath("$.items[0].status").value("READY"));
        assertThat(sys(() -> jdbc.queryForObject("select next_run_at > now() from export_schedule where id = ?", Boolean.class, id))).isTrue();

        // Change with If-Match (a stale version is a conflict), pause, then remove.
        String version = JsonPath.read(call(get(URL + "/schedules"), accountant).andReturn().getResponse().getContentAsString(), "$[0].version").toString();
        String change = body.replace("\"recipients\":[", "\"active\":false,\"recipients\":[");
        call(put(URL + "/schedules/" + id).header("If-Match", "\"" + (Long.parseLong(version) + 5) + "\"").contentType(MediaType.APPLICATION_JSON).content(change), accountant).andExpect(status().isConflict());
        call(put(URL + "/schedules/" + id).contentType(MediaType.APPLICATION_JSON).content(change), accountant).andExpect(status().isPreconditionRequired());
        call(put(URL + "/schedules/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(change), accountant).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        // A schedule whose owner no longer holds the permission is paused, not sent.
        TenantContext.runAsSystem(() -> jdbc.update("update export_schedule set active = true, next_run_at = now() - interval '1 hour' where id = ?", id));
        TenantContext.runAsSystem(() -> jdbc.update("delete from user_role where role = 'BRANCH_MANAGER' and user_id in (select created_by from export_schedule where id = ?)", id));
        scheduleJob.run();
        call(get(URL + "/schedules"), owner.bearer()).andExpect(jsonPath("$[0].lastStatus").value("SKIPPED")).andExpect(jsonPath("$[0].active").value(false));
        call(delete(URL + "/schedules/" + id), owner.bearer()).andExpect(status().isNoContent());
        call(get(URL + "/schedules"), owner.bearer()).andExpect(jsonPath("$.length()").value(0));
    }

    private void setting(SignedUp who, String key, String value) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into tenant_setting (tenant_id, key, value, updated_at) values (?, ?, ?, now())", who.tenantId(), key, value));
    }

    private <T> T sys(java.util.function.Supplier<T> work) {
        return TenantContext.callAsSystem(work);
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
