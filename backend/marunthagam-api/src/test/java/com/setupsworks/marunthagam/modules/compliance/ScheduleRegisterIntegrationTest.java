package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The Schedule H / H1 register view (/api/v1/compliance/registers, CMP-01, RPT-09) on PostgreSQL 17: entries built from
 * captured prescriptions, access purpose and access events, audit without patient fields, filters, the CSV and its
 * injection guard and cap, permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=register-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test",
        "meno.compliance.register.export-max-rows=3",
        "meno.compliance.register.max-range-days=400"
})
@AutoConfigureMockMvc
class ScheduleRegisterIntegrationTest {

    private static final String BASE = "/api/v1/compliance/registers";
    private static final String RX = "/api/v1/prescriptions";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String PURPOSE = "purpose=PHARMACY_AUDIT";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired com.setupsworks.marunthagam.modules.compliance.api.ScheduleRegisterRecorder recorder;

    @Test
    void buildsTheRegisterFromPrescriptionsAndLogsEveryOpening() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "reg-owner", "register-terms");
        UUID branch = branch(owner);
        String b = owner.bearer();
        mvc.perform(put("/api/v1/drug-schedules/H").header("Authorization", b).header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"rxRequired\":true,\"registerRequired\":true,\"retentionYears\":3,\"source\":\"synthetic test setting\"}"))
                .andExpect(status().isOk());
        UUID doctor = doctor(owner, "Dr Synthetic Prescriber", "12 Test Road", "Test Town", "600001");
        UUID invoice = invoice(owner, branch, "INV/26-27/000001");
        String h1 = rx(owner, branch, "H1", "RX-H1-1", "2026-12-01", doctor, invoice, "9 Synthetic Lane, Test Town",
                line("=SUM(1)+Synthetic Tablet", "2.5000") + "," + line("Synthetic Syrup", "10"));
        UUID h1Id = UUID.fromString(JsonPath.read(h1, "$.id"));
        rx(owner, branch, "H", "RX-H-1", "2026-11-15", null, null, null, line("Synthetic Capsule", "30"));
        String x = rx(owner, branch, "X", "RX-X-1", "2026-12-02", null, null, null, line("Synthetic X Tablet", "1"));
        UUID xId = UUID.fromString(JsonPath.read(x, "$.id"));

        // Options: configured schedules that the platform list has, the H1 default, the branch and the limits.
        call(get(BASE + "/options"), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[*].code").value(org.hamcrest.Matchers.containsInAnyOrder("H", "H1", "X", "NDPS")))
                .andExpect(jsonPath("$.defaultSchedule").value("H1"))
                .andExpect(jsonPath("$.branches.length()").value(1))
                .andExpect(jsonPath("$.defaultPurpose").value("PHARMACY_AUDIT"))
                .andExpect(jsonPath("$.limits.exportMaxRows").value(3))
                .andExpect(jsonPath("$.limits.maxRangeDays").value(400));

        // The default schedule is H1; patient and prescriber particulars are open, quantities have no trailing zeros.
        call(get(BASE + "/entries?" + PURPOSE), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(h1Id.toString()))
                .andExpect(jsonPath("$.items[0].rxNumber").value("RX-H1-1"))
                .andExpect(jsonPath("$.items[0].rxDate").value("2026-12-01"))
                .andExpect(jsonPath("$.items[0].schedule").value("H1"))
                .andExpect(jsonPath("$.items[0].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[0].prescriberName").value("Dr Synthetic Prescriber"))
                .andExpect(jsonPath("$.items[0].prescriberAddress").value("12 Test Road, Test Town, 600001"))
                .andExpect(jsonPath("$.items[0].patientName").value("Synthetic Patient"))
                .andExpect(jsonPath("$.items[0].patientAddress").value("9 Synthetic Lane, Test Town"))
                .andExpect(jsonPath("$.items[0].lines.length()").value(2))
                .andExpect(jsonPath("$.items[0].lines[0].quantity").value("2.5"))
                .andExpect(jsonPath("$.items[0].lines[1].quantity").value("10"))
                .andExpect(jsonPath("$.items[0].saleNumber").value("INV/26-27/000001"))
                .andExpect(jsonPath("$.items[0].keepUntil").doesNotExist())
                .andExpect(jsonPath("$.summary.entries").value(1)).andExpect(jsonPath("$.summary.lines").value(2));
        // Schedule H has retention years stored, so the keep-until date is shown; a prescriber with no master address has none.
        call(get(BASE + "/entries?schedule=h&" + PURPOSE), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].rxNumber").value("RX-H-1"))
                .andExpect(jsonPath("$.items[0].keepUntil").value("2029-11-15"))
                .andExpect(jsonPath("$.items[0].prescriberName").doesNotExist())
                .andExpect(jsonPath("$.items[0].prescriberAddress").doesNotExist())
                .andExpect(jsonPath("$.items[0].patientAddress").doesNotExist());
        // Schedule X uses the captured-prescription view; the separate statutory format and duplicate-copy rule remain unconfirmed.
        call(get(BASE + "/entries?schedule=X&" + PURPOSE), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(xId.toString()))
                .andExpect(jsonPath("$.items[0].schedule").value("X"));

        // Every opening stores access events (purpose, actor) and one audit entry without any patient field.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from prescription_access_event where prescription_id = ? and purpose = 'PHARMACY_AUDIT'",
                    Integer.class, h1Id)).isEqualTo(1);
            Integer audits = jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'PRESCRIPTION_ACCESS' and summary like '%register%'",
                    Integer.class, owner.tenantId());
            assertThat(audits).isGreaterThanOrEqualTo(2);
            Integer leaks = jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and (coalesce(after::text, '') || summary) ~* 'Synthetic (Patient|Lane)|Prescriber|RX-H1'",
                    Integer.class, owner.tenantId());
            assertThat(leaks).isZero();
            return null;
        });

        // Purpose is required and closed; schedule, dates, branch and search are validated.
        call(get(BASE + "/entries"), b).andExpect(status().isBadRequest());
        call(get(BASE + "/entries?purpose=CURIOSITY"), b).andExpect(status().isBadRequest());
        call(get(BASE + "/entries?schedule=ZZ&" + PURPOSE), b).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_REGISTER_SCHEDULE_INVALID"));
        // A platform schedule that is not a register schedule (G) is not offered either.
        call(get(BASE + "/entries?schedule=G&" + PURPOSE), b).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_REGISTER_SCHEDULE_INVALID"));
        call(get(BASE + "/entries?from=2026-12-02&to=2026-12-01&" + PURPOSE), b).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DATE_RANGE_INVALID"));
        call(get(BASE + "/entries?from=2024-01-01&to=2026-12-01&" + PURPOSE), b).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_REGISTER_RANGE_TOO_LONG"));
        call(get(BASE + "/entries?q=a&" + PURPOSE), b).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_SEARCH_TOO_SHORT"));
        call(get(BASE + "/entries?size=101&" + PURPOSE), b).andExpect(status().isBadRequest());
        call(get(BASE + "/entries?branchId=" + UUID.randomUUID() + "&" + PURPOSE), b).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BRANCH_UNAVAILABLE"));

        // Filters narrow the set: dates, branch, drug name and Rx number; the patient name is never searched.
        call(get(BASE + "/entries?from=2026-12-02&" + PURPOSE), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/entries?from=2026-12-01&to=2026-12-01&branchId=" + branch + "&" + PURPOSE), b)
                .andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/entries?q=syrup&" + PURPOSE), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/entries?q=rx-h1&" + PURPOSE), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/entries?q=capsule&" + PURPOSE), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/entries?q=Synthetic Patient&" + PURPOSE), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/entries?page=5&" + PURPOSE), b).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(1));

        // Read only: nothing here writes or deletes entries.
        mvc.perform(post(BASE + "/entries").header("Authorization", b).contentType(JSON).content("{}"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void downloadsCsvWithAnInjectionGuardAndACap() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "reg-csv", "register-terms");
        UUID branch = branch(owner);
        String b = owner.bearer();
        UUID doctor = doctor(owner, "=cmd|' /C calc'!A0", "1 Test Road", "Test Town", "600001");
        rx(owner, branch, "H1", "RX-C-1", "2026-12-03", doctor, null, "@Synthetic Lane, Test Town, \"B\" block",
                line("+Synthetic Tablet", "1") + "," + line("Plain Tablet", "4"));
        rx(owner, branch, "H1", "RX-C-2", "2026-12-02", null, null, null, "");

        String csv = mvc.perform(get(BASE + "/entries/export?" + PURPOSE).header("Authorization", b))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.matchesPattern(
                        "attachment; filename=\"schedule-h1-register-\\d{8}\\.csv\"")))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n");
        assertThat(lines[0]).isEqualTo("﻿Date,Rx number,Schedule,Branch,Prescriber,Prescriber address,Patient,Patient address,Drug,Quantity,Manufacturer,Batch,Expiry,Sale number,Keep until");
        // One row per drug; an entry with no drug is one row; newest date first.
        assertThat(lines).hasSize(4);
        assertThat(lines[1]).startsWith("2026-12-03,RX-C-1,H1,Main shop,'=cmd|' /C calc'!A0,\"1 Test Road, Test Town, 600001\",");
        assertThat(lines[1]).contains("\"'@Synthetic Lane, Test Town, \"\"B\"\" block\"").contains("'+Synthetic Tablet,1");
        assertThat(lines[2]).contains("Plain Tablet,4");
        assertThat(lines[3]).startsWith("2026-12-02,RX-C-2,H1,Main shop,,,Synthetic Patient,,,,");
        assertThat(lines[3].substring(1)).doesNotStartWith("=");

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select count(*) from prescription_access_event where tenant_id = ?", Integer.class, owner.tenantId()))
                    .isEqualTo(2);
            assertThat(jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and summary like 'Downloaded the register%'",
                    Integer.class, owner.tenantId())).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and (coalesce(after::text, '') || summary) ~* 'Synthetic|calc|RX-C'",
                    Integer.class, owner.tenantId())).isZero();
            return null;
        });

        // An empty result is a header-only file; the purpose and filters are validated like the page.
        mvc.perform(get(BASE + "/entries/export?schedule=NDPS&" + PURPOSE).header("Authorization", b)).andExpect(status().isOk());
        mvc.perform(get(BASE + "/entries/export").header("Authorization", b)).andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/entries/export?schedule=ZZ&" + PURPOSE).header("Authorization", b)).andExpect(status().isBadRequest());

        // Past the configured row cap (3 here) the download is refused and nothing is opened or logged.
        rx(owner, branch, "H1", "RX-C-3", "2026-12-01", null, null, null, "");
        rx(owner, branch, "H1", "RX-C-4", "2026-11-30", null, null, null, "");
        int events = jdbc.queryForObject("select count(*) from prescription_access_event where tenant_id = ?", Integer.class, owner.tenantId());
        mvc.perform(get(BASE + "/entries/export?" + PURPOSE).header("Authorization", b)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_REGISTER_EXPORT_TOO_LARGE"));
        assertThat(jdbc.queryForObject("select count(*) from prescription_access_event where tenant_id = ?", Integer.class, owner.tenantId()))
                .isEqualTo(events);
        mvc.perform(get(BASE + "/entries/export?from=2026-12-02&" + PURPOSE).header("Authorization", b)).andExpect(status().isOk());
    }

    @Test
    void checksPermissionsAndKeepsTenantsApart() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "reg-a", "register-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "reg-b", "register-terms");
        UUID branchA = branch(a);
        UUID branchB = branch(other);
        rx(a, branchA, "H1", "RX-A-1", "2026-12-01", null, null, "1 Synthetic Lane", line("Synthetic Tablet", "1"));

        for (String path : new String[] { "/entries?" + PURPOSE, "/entries/export?" + PURPOSE, "/options" }) {
            mvc.perform(get(BASE + path)).andExpect(status().isUnauthorized());
            for (String role : new String[] { "ACCOUNTANT", "BILLING_OPERATOR", "BRANCH_MANAGER" }) {
                mvc.perform(get(BASE + path).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden());
            }
        }
        for (String role : new String[] { "PHARMACIST", "AUDITOR" }) {
            // An auditor or pharmacist with no branch assignment sees an empty register, never another branch's.
            mvc.perform(get(BASE + "/options").header("Authorization", staffBearer(a, role))).andExpect(status().isOk());
            mvc.perform(get(BASE + "/entries?" + PURPOSE).header("Authorization", staffBearer(a, role))).andExpect(status().isOk());
        }

        // The other tenant sees nothing of tenant A, and cannot name its branch.
        call(get(BASE + "/entries?" + PURPOSE), other.bearer()).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/entries?branchId=" + branchA + "&" + PURPOSE), other.bearer()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BRANCH_UNAVAILABLE"));
        call(get(BASE + "/entries/export?" + PURPOSE), other.bearer()).andExpect(status().isOk());
        call(get(BASE + "/options"), other.bearer()).andExpect(jsonPath("$.branches.length()").value(1))
                .andExpect(jsonPath("$.branches[0].id").value(branchB.toString()));
        call(get(BASE + "/entries?" + PURPOSE), a.bearer()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void recordsTheRegisterEntryOfASaleOnceAndShowsMakerBatchAndExpiry() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "reg-rec-a", "register-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "reg-rec-b", "register-terms");
        UUID branch = branch(a);
        branch(other);
        UUID invoice = invoice(a, branch, "INV/26-27/000009");
        var entry = new com.setupsworks.marunthagam.modules.compliance.api.ScheduleRegisterRecorder.Entry(branch, invoice, "h1", "RX-SALE-1",
                java.time.LocalDate.parse("2026-12-05"), "Synthetic Buyer", "3 Synthetic Lane", null, java.util.List.of(
                        new com.setupsworks.marunthagam.modules.compliance.api.ScheduleRegisterRecorder.Supply("Synthetic Tablet",
                                new java.math.BigDecimal("4"), "Synthetic Maker", "B-77", java.time.LocalDate.parse("2027-10-31"))));
        var first = TenantContext.callAs(a.tenantId(), a.userId(), () -> recorder.record(entry));
        var again = TenantContext.callAs(a.tenantId(), a.userId(), () -> recorder.record(entry));
        assertThat(first.created()).isTrue();
        assertThat(again.created()).isFalse();
        assertThat(again.id()).isEqualTo(first.id());

        call(get(BASE + "/entries?" + PURPOSE), a.bearer()).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.id().toString()))
                .andExpect(jsonPath("$.items[0].saleNumber").value("INV/26-27/000009"))
                .andExpect(jsonPath("$.items[0].patientName").value("Synthetic Buyer"))
                .andExpect(jsonPath("$.items[0].lines[0].manufacturer").value("Synthetic Maker"))
                .andExpect(jsonPath("$.items[0].lines[0].batchNo").value("B-77"))
                .andExpect(jsonPath("$.items[0].lines[0].expiryDate").value("2027-10-31"));
        call(get(BASE + "/entries/export?" + PURPOSE), a.bearer()).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(org.hamcrest.Matchers.containsString("B-77")));

        // Another pharmacy cannot record against this sale, and cannot see the entry.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.callAs(other.tenantId(), other.userId(), () -> recorder.record(entry)))
                .isInstanceOf(com.setupsworks.marunthagam.common.error.MarunthagamException.class);
        call(get(BASE + "/entries?" + PURPOSE), other.bearer()).andExpect(jsonPath("$.totalItems").value(0));
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    /** CMP-02: where the duplicate copy is filed, recorded once and kept for the longer of the two periods. */
    @Test
    void recordsAScheduleXCopyOnceAndListsWhatIsMissing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "reg-x-a", "register-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "reg-x-b", "register-terms");
        UUID branch = branch(a);
        String url = "/api/v1/compliance/schedule-x";
        String older = JsonPath.read(rx(a, branch, "X", "RX-X-OLD", "2026-10-02", null, null, null, ""), "$.id");
        String newer = JsonPath.read(rx(a, branch, "X", "RX-X-NEW", "2026-11-02", null, null, null, ""), "$.id");
        String h1 = JsonPath.read(rx(a, branch, "H1", "RX-H1", "2026-11-02", null, null, null, ""), "$.id");
        mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.missing").value(2)).andExpect(jsonPath("$.copies[0].prescriptionId").value(newer))
                .andExpect(jsonPath("$.copies[0].fileReference").doesNotExist())
                .andExpect(jsonPath("$.receipts.length()").value(0));

        mvc.perform(copy(a.bearer(), newer, " File 7 ")).andExpect(status().isOk()).andExpect(jsonPath("$.missing").value(1))
                .andExpect(jsonPath("$.copies[0].prescriptionId").value(older)) // still missing, so first
                .andExpect(jsonPath("$.copies[1].rxNumber").value("RX-X-NEW")).andExpect(jsonPath("$.copies[1].fileReference").value("File 7"))
                .andExpect(jsonPath("$.copies[1].retainUntil").value("2028-11-02"));
        // It is evidence: a second save changes nothing.
        mvc.perform(copy(a.bearer(), newer, "File 9")).andExpect(status().isOk())
                .andExpect(jsonPath("$.copies[1].fileReference").value("File 7"));
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'SCHEDULE_X_COPY'", Integer.class))).isEqualTo(1);

        mvc.perform(copy(a.bearer(), h1, "File 8")).andExpect(status().isNotFound());
        mvc.perform(copy(other.bearer(), older, "File 8")).andExpect(status().isNotFound());
        mvc.perform(get(url).header("Authorization", other.bearer())).andExpect(jsonPath("$.copies.length()").value(0));
        // An auditor reads the records and records nothing.
        String auditor = staffBearer(a, "AUDITOR");
        mvc.perform(get(url).header("Authorization", auditor)).andExpect(status().isOk());
        mvc.perform(copy(auditor, older, "File 8")).andExpect(status().isForbidden());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder copy(String bearer, String rx, String file) {
        return post("/api/v1/compliance/schedule-x/copies").header("Authorization", bearer).contentType(JSON)
                .content("{\"prescriptionId\":\"" + rx + "\",\"fileReference\":\"" + file + "\"}");
    }

    private static String line(String drug, String qty) {
        return "{\"drugName\":\"" + drug + "\",\"quantity\":" + qty
                + ",\"manufacturer\":\"Synthetic Maker\",\"batchNo\":\"B-1\",\"expiryDate\":\"2027-12-31\"}";
    }

    private String rx(SignedUp who, UUID branch, String schedule, String rxNo, String date, UUID doctor, UUID invoice,
            String address, String lines) throws Exception {
        StringBuilder json = new StringBuilder("{\"branchId\":\"" + branch + "\",\"schedule\":\"" + schedule + "\",\"rxNumber\":\""
                + rxNo + "\",\"rxDate\":\"" + date + "\",\"patientName\":\"Synthetic Patient\"");
        if (doctor != null) json.append(",\"doctorId\":\"").append(doctor).append('"');
        if (invoice != null) json.append(",\"invoiceId\":\"").append(invoice).append('"');
        if (address != null) json.append(",\"patientAddress\":\"").append(address.replace("\"", "\\\"")).append('"');
        if (!lines.isEmpty()) json.append(",\"lines\":[").append(lines).append(']');
        return mvc.perform(post(RX).header("Authorization", who.bearer()).contentType(JSON).content(json.append('}').toString()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private UUID doctor(SignedUp who, String name, String line1, String city, String pin) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into doctor (id, tenant_id, name, address_line1, pincode, state_code, city, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, '33', ?, true, now(), now())""", id, who.tenantId(), name, line1, pin, city));
        return id;
    }

    private UUID invoice(SignedUp who, UUID branch, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, branch);
            UUID fy = Uuids.v7();
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())", fy, who.tenantId(), company);
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, status, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, '2026-12-01', 'POSTED', now(), now(), now())""", id, who.tenantId(), branch, company, fy, docNo);
            return null;
        });
        return id;
    }

    private UUID branch(SignedUp owner) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        Instant now = Instant.now();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Synthetic Test Pharmacy', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', ?, ?)
                    """, company, owner.tenantId(), java.sql.Timestamp.from(now), java.sql.Timestamp.from(now));
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', ?, ?)
                    """, branch, owner.tenantId(), company, java.sql.Timestamp.from(now), java.sql.Timestamp.from(now));
            return null;
        });
        return branch;
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
