package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Testcontainers;

/** PostgreSQL coverage for vault encryption, access-purpose logging, encrypted files and cross-tenant isolation. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=prescription-terms",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class PrescriptionIntegrationTest {

    private static final String BASE = "/api/v1/prescriptions";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void encryptsAndLogsRestrictedReadsAndKeepsOtherTenantsOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rx-owner", "prescription-terms");
        UUID branch = branch(owner);
        mvc.perform(put("/api/v1/drug-schedules/H").header("Authorization", owner.bearer())
                .header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"rxRequired\":true,\"registerRequired\":true,\"retentionYears\":7,\"source\":\"synthetic test setting\"}"))
                .andExpect(status().isOk());

        String response = mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content("{\"branchId\":\"%s\",\"schedule\":\"H\",\"rxNumber\":\"RX-TEST-1\",\"patientName\":\"Synthetic Patient\"}".formatted(branch)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.retentionYears").value(7))
                .andReturn().getResponse().getContentAsString();
        UUID prescriptionId = UUID.fromString(JsonPath.read(response, "$.id"));

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            byte[] ciphertext = jdbc.queryForObject("select patient_ciphertext from prescription where id = ?", byte[].class, prescriptionId);
            assertThat(new String(ciphertext, StandardCharsets.UTF_8)).doesNotContain("Synthetic Patient");
            assertThat(jdbc.queryForObject("select retention_start_date is not null from prescription where id = ?", Boolean.class, prescriptionId)).isTrue();
            assertThat(jdbc.queryForObject("select count(*) from prescription where id = ? and patient_ciphertext <> patient_nonce", Integer.class, prescriptionId)).isEqualTo(1);
            return null;
        });

        mvc.perform(get(BASE).header("Authorization", owner.bearer()).queryParam("purpose", "PHARMACY_AUDIT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].patientName").doesNotExist());
        mvc.perform(get(BASE + "/" + prescriptionId).header("Authorization", owner.bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/" + prescriptionId).header("Authorization", owner.bearer()).queryParam("purpose", "CUSTOMER_REQUEST"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.patientName").value("Synthetic Patient"));

        byte[] pdf = "%PDF-1.4 synthetic attachment".getBytes(StandardCharsets.US_ASCII);
        MvcResult upload = mvc.perform(multipart(BASE + "/" + prescriptionId + "/attachments")
                .file(new MockMultipartFile("file", "private-name.pdf", "application/pdf", pdf))
                .header("Authorization", owner.bearer())).andExpect(status().isCreated()).andReturn();
        UUID attachmentId = UUID.fromString(JsonPath.read(upload.getResponse().getContentAsString(), "$.id"));
        mvc.perform(get(BASE + "/" + prescriptionId + "/attachments/" + attachmentId + "/content")
                .header("Authorization", owner.bearer()).queryParam("purpose", "DISPENSING"))
                .andExpect(status().isOk());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            assertThat(jdbc.queryForObject("select original_name from prescription_attachment where id = ?", String.class, attachmentId))
                    .isEqualTo("prescription.pdf");
            assertThat(jdbc.queryForObject("select count(*) from prescription_access_event where prescription_id = ?", Integer.class, prescriptionId))
                    .isGreaterThanOrEqualTo(3);
            return null;
        });

        SignedUp other = CrossTenantSupport.signUp(mvc, "rx-other", "prescription-terms");
        mvc.perform(get(BASE + "/" + prescriptionId).header("Authorization", other.bearer()).queryParam("purpose", "LEGAL_INSPECTION"))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/" + prescriptionId + "/attachments/" + attachmentId + "/content")
                .header("Authorization", other.bearer()).queryParam("purpose", "LEGAL_INSPECTION"))
                .andExpect(status().isNotFound());
    }

    @Test
    void linksTheDoctorAndVerifiesTheInvoiceAgainstThisTenantAndBranch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rx-link-owner", "prescription-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "rx-link-other", "prescription-terms");
        UUID branch = branch(owner);
        UUID invoice = invoice(owner, branch, "INV/26-27/000001");
        UUID otherBranch = otherBranch(owner);
        UUID foreignInvoice = invoice(other, branch(other), "INV/26-27/000009");
        UUID doctor = doctor(owner, "Dr Synthetic Prescriber", true);
        UUID inactiveDoctor = doctor(owner, "Dr Synthetic Inactive", false);
        UUID foreignDoctor = doctor(other, "Dr Synthetic Foreign", true);
        mvc.perform(put("/api/v1/drug-schedules/H").header("Authorization", owner.bearer())
                .header("If-Match", "\"0\"").contentType(JSON)
                .content("{\"rxRequired\":true,\"registerRequired\":true,\"retentionYears\":7,\"source\":\"synthetic test setting\"}"))
                .andExpect(status().isOk());

        String created = mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, invoice, doctor, "typed text is ignored")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.doctorName").value("Dr Synthetic Prescriber"))
                .andExpect(jsonPath("$.invoiceNumber").value("INV/26-27/000001"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(created, "$.id"));
        mvc.perform(get(BASE + "/" + id).header("Authorization", owner.bearer()).queryParam("purpose", "DISPENSING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.doctorId").value(doctor.toString()))
                .andExpect(jsonPath("$.doctorName").value("Dr Synthetic Prescriber"));

        // An invoice id alone is enough; the number comes from the sales record.
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, invoice, null, null))).andExpect(status().isCreated());
        // A number without an invoice is refused.
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, null, null, "INV-1"))).andExpect(status().isBadRequest());
        // Another tenant's invoice or doctor looks missing; an invoice of another branch and an inactive doctor are refused.
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, foreignInvoice, null, null))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_NOT_FOUND"));
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, invoice(owner, otherBranch, "INV/26-27/000002"), null, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_BRANCH_MISMATCH"));
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, null, foreignDoctor, null))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DOCTOR_NOT_FOUND"));
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(body(branch, null, inactiveDoctor, null))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_DOCTOR_INACTIVE"));
        // The other tenant cannot read this record or see its doctor.
        mvc.perform(get(BASE + "/" + id).header("Authorization", other.bearer()).queryParam("purpose", "LEGAL_INSPECTION"))
                .andExpect(status().isNotFound());
    }

    @Test
    void sealsThePatientAddressAndKeepsTheRegisterLinesImmutable() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rx-reg-owner", "prescription-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "rx-reg-other", "prescription-terms");
        UUID branch = branch(owner);
        String line = "{\"drugName\":\"Synthetic Tablet\",\"quantity\":10,\"manufacturer\":\"Synthetic Maker\",\"batchNo\":\"B-TEST-1\",\"expiryDate\":\"2027-12-31\"}";
        String head = "{\"branchId\":\"" + branch + "\",\"schedule\":\"H\",\"patientName\":\"Synthetic Patient\"";

        String created = mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(head + ",\"patientAddress\":\"7 Synthetic Lane, Test Town\",\"lines\":[" + line + "]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(created, "$.id"));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            byte[] sealed = jdbc.queryForObject("select patient_address_ciphertext from prescription where id = ?", byte[].class, id);
            assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("Synthetic Lane");
            assertThat(jdbc.queryForObject("select count(*) from prescription_line where prescription_id = ?", Integer.class, id)).isEqualTo(1);
            return null;
        });
        mvc.perform(get(BASE + "/" + id).header("Authorization", owner.bearer()).queryParam("purpose", "DISPENSING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.patientAddress").value("7 Synthetic Lane, Test Town"))
                .andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].batchNo").value("B-TEST-1"))
                .andExpect(jsonPath("$.lines[0].expiryDate").value("2027-12-31"));
        mvc.perform(get(BASE).header("Authorization", owner.bearer()).queryParam("purpose", "PHARMACY_AUDIT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].patientAddress").doesNotExist());
        mvc.perform(get(BASE + "/" + id).header("Authorization", other.bearer()).queryParam("purpose", "LEGAL_INSPECTION"))
                .andExpect(status().isNotFound());

        // A capture without address or lines is still valid; an incomplete or empty line is refused.
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON).content(head + "}"))
                .andExpect(status().isCreated());
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(head + ",\"lines\":[" + line.replace("\"batchNo\":\"B-TEST-1\",", "") + "]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(head + ",\"lines\":[" + line.replace("\"quantity\":10", "\"quantity\":0") + "]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content(head + ",\"patientAddress\":\"" + "x".repeat(301) + "\"}"))
                .andExpect(status().isBadRequest());

        // Register entries cannot be changed or deleted, even by SQL.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("update prescription_line set batch_no = 'X' where prescription_id = ?", id))
                    .hasMessageContaining("cannot be changed or deleted");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("delete from prescription_line where prescription_id = ?", id))
                    .hasMessageContaining("cannot be changed or deleted");
            return null;
        });
    }

    private static String body(UUID branch, UUID invoice, UUID doctor, String invoiceNumber) {
        StringBuilder json = new StringBuilder("{\"branchId\":\"" + branch + "\",\"schedule\":\"H\",\"patientName\":\"Synthetic Patient\"");
        if (invoice != null) json.append(",\"invoiceId\":\"").append(invoice).append('"');
        if (invoiceNumber != null) json.append(",\"invoiceNumber\":\"").append(invoiceNumber).append('"');
        if (doctor != null) json.append(",\"doctorId\":\"").append(doctor).append('"');
        return json.append('}').toString();
    }

    private UUID doctor(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "insert into doctor (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, ?, ?, now(), now())",
                id, who.tenantId(), name, active));
        return id;
    }

    private UUID otherBranch(SignedUp owner) {
        UUID branch = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                select ?, tenant_id, company_id, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now()
                  from branch where tenant_id = ? limit 1""", branch, owner.tenantId()));
        return branch;
    }

    /** One posted invoice header on the tenant's first company and a financial year made for it. */
    private UUID invoice(SignedUp who, UUID branch, String docNo) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, branch);
            UUID fy = jdbc.query("select id from financial_year where company_id = ? limit 1", rs -> rs.next() ? rs.getObject(1, UUID.class) : null, company);
            if (fy == null) {
                fy = Uuids.v7();
                jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())", fy, who.tenantId(), company);
            }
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
}
