package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Prescription-linked billing (POS-06): the billing view and linking a captured prescription to a posted sale. */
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
class PrescriptionBillingIntegrationTest {

    private static final String BASE = "/api/v1/prescriptions";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String PASSWORD = "staff-pass-12345";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void showsTheBillingViewWithoutPatientIdentityAndLogsTheAccess() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rxb-view", "prescription-terms");
        UUID branch = branch(owner);
        UUID rx = capture(owner, branch, true);

        String body = mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.rxNumber").value("RX-SYN-1"))
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.schedule").value("H"))
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.lines[0].drugName").value("Synthetic Tablet"))
                .andExpect(jsonPath("$.lines[0].quantity").value(10))
                .andExpect(jsonPath("$.linkedInvoice").doesNotExist())
                .andExpect(jsonPath("$.canLink").value(true))
                .andReturn().getResponse().getContentAsString();
        // Nothing that identifies the patient (or the register's batch particulars) is in the payload.
        assertThat(body).doesNotContain("Synthetic Patient").doesNotContain("Synthetic Lane")
                .doesNotContain("patientName").doesNotContain("patientAddress").doesNotContain("batchNo");
        Integer logged = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from prescription_access_event where prescription_id = ? and purpose = 'DISPENSING'", Integer.class, rx));
        assertThat(logged).isEqualTo(1);
    }

    @Test
    void linksOnceToAPostedSaleOfTheSameBranchAndIsIdempotentForTheSameSale() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rxb-link", "prescription-terms");
        UUID branch = branch(owner);
        UUID rx = capture(owner, branch, false);
        UUID invoice = invoice(owner, branch, "INV/26-27/000101", "POSTED");
        UUID other = invoice(owner, branch, "INV/26-27/000102", "POSTED");

        // Not found: draft, cancelled, unknown. Refused: another branch.
        mvc.perform(link(rx, owner, invoice(owner, branch, "INV/26-27/000103", "DRAFT"), "\"1\""))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_NOT_FOUND"));
        mvc.perform(link(rx, owner, invoice(owner, branch, "INV/26-27/000104", "CANCELLED"), "\"1\""))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_NOT_FOUND"));
        mvc.perform(link(rx, owner, Uuids.v7(), "\"1\""))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_NOT_FOUND"));
        mvc.perform(link(rx, owner, invoice(owner, otherBranch(owner), "INV/26-27/000105", "POSTED"), "\"1\""))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_BRANCH_MISMATCH"));
        // Body and header rules.
        mvc.perform(post(BASE + "/" + rx + "/invoice-link").header("Authorization", owner.bearer()).contentType(JSON)
                .content("{\"invoiceId\":\"" + invoice + "\"}")).andExpect(status().isPreconditionRequired());
        mvc.perform(post(BASE + "/" + rx + "/invoice-link").header("Authorization", owner.bearer()).header("If-Match", "\"1\"")
                .contentType(JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(link(rx, owner, invoice, "\"9\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));

        mvc.perform(link(rx, owner, invoice, "\"1\"")).andExpect(status().isOk()).andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.linkedInvoice.invoiceId").value(invoice.toString()))
                .andExpect(jsonPath("$.linkedInvoice.docNo").value("INV/26-27/000101"))
                .andExpect(jsonPath("$.canLink").value(false)).andExpect(jsonPath("$.version").value(2));
        assertThat(audits(owner, rx, "Linked a prescription to a sale")).isEqualTo(1);

        // The same sale again: unchanged, no new version and no new audit entry (even with a stale tag).
        mvc.perform(link(rx, owner, invoice, "\"1\"")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        mvc.perform(link(rx, owner, invoice, "\"2\"")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        assertThat(audits(owner, rx, "Linked a prescription to a sale")).isEqualTo(1);
        // A different sale is refused; linking is not edited.
        mvc.perform(link(rx, owner, other, "\"2\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PRESCRIPTION_ALREADY_LINKED"));
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedInvoice.docNo").value("INV/26-27/000101")).andExpect(jsonPath("$.canLink").value(false));
    }

    @Test
    void keepsOtherBusinessesOutAndChecksPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rxb-iso", "prescription-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "rxb-iso-other", "prescription-terms");
        UUID branch = branch(owner);
        UUID rx = capture(owner, branch, false);
        UUID invoice = invoice(owner, branch, "INV/26-27/000201", "POSTED");
        UUID foreignInvoice = invoice(other, branch(other), "INV/26-27/000299", "POSTED");

        mvc.perform(get(BASE + "/" + rx + "/billing")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + rx + "/invoice-link").contentType(JSON).content("{}")).andExpect(status().isUnauthorized());
        // Another business sees the same 404 as a missing record, on both endpoints.
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", other.bearer()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMPLIANCE_PRESCRIPTION_NOT_FOUND"));
        mvc.perform(link(rx, other, foreignInvoice, "\"1\"")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PRESCRIPTION_NOT_FOUND"));
        mvc.perform(get(BASE + "/" + Uuids.v7() + "/billing").header("Authorization", owner.bearer()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("COMPLIANCE_PRESCRIPTION_NOT_FOUND"));
        // The other business's sale is never linkable here.
        mvc.perform(link(rx, owner, foreignInvoice, "\"1\"")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_INVOICE_NOT_FOUND"));

        // No prescription permission at all: 403 on both.
        String accountant = bearerFor(staff(owner, "ACCOUNTANT"));
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", accountant)).andExpect(status().isForbidden());
        mvc.perform(link(rx, accountant, invoice, "\"1\"")).andExpect(status().isForbidden());
        // An auditor may see the billing view (view permission) but not link, and canLink says so.
        AppUser auditor = staff(owner, "AUDITOR");
        assign(owner, auditor, branch);
        String auditorBearer = bearerFor(auditor);
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", auditorBearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canLink").value(false));
        mvc.perform(link(rx, auditorBearer, invoice, "\"1\"")).andExpect(status().isForbidden());
        // A billing operator links (and may open the billing view) but only at a branch they work at.
        AppUser cashier = staff(owner, "BILLING_OPERATOR");
        String cashierBearer = bearerFor(cashier);
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", cashierBearer)).andExpect(status().isNotFound());
        assign(owner, cashier, branch);
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", cashierBearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canLink").value(true));
        mvc.perform(link(rx, cashierBearer, invoice, "\"1\"")).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedInvoice.docNo").value("INV/26-27/000201"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder unlink(UUID rx, String bearer, String reason, String ifMatch) {
        return post("/api/v1/prescriptions/{id}/invoice-unlink", rx).header("Authorization", bearer).header("If-Match", ifMatch)
                .contentType(JSON).content("{\"reason\":\"" + reason + "\"}");
    }

    @Test
    void aWrongLinkIsTakenOffWithAReasonAndStaysInTheHistory() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rxb-unlink", "prescription-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "rxb-unlink-b", "prescription-terms");
        UUID branch = branch(owner);
        UUID rx = capture(owner, branch, false);
        UUID wrong = invoice(owner, branch, "INV/26-27/000301", "POSTED");
        UUID right = invoice(owner, branch, "INV/26-27/000302", "POSTED");
        mvc.perform(unlink(rx, owner.bearer(), "Wrong bill", "\"1\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PRESCRIPTION_NOT_LINKED"));
        mvc.perform(link(rx, owner, wrong, "\"1\"")).andExpect(status().isOk()).andExpect(jsonPath("$.canUnlink").value(true));

        mvc.perform(unlink(rx, owner.bearer(), "  x ", "\"2\"")).andExpect(status().isBadRequest());
        mvc.perform(unlink(rx, owner.bearer(), "Wrong bill", "\"1\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        mvc.perform(unlink(rx, other.bearer(), "Wrong bill", "\"2\"")).andExpect(status().isNotFound());
        AppUser cashier = staff(owner, "BILLING_OPERATOR");
        assign(owner, cashier, branch);
        mvc.perform(unlink(rx, bearerFor(cashier), "Wrong bill", "\"2\"")).andExpect(status().isForbidden());

        mvc.perform(unlink(rx, owner.bearer(), " Picked the  wrong bill ", "\"2\"")).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"3\"")).andExpect(jsonPath("$.linkedInvoice").doesNotExist())
                .andExpect(jsonPath("$.canLink").value(true)).andExpect(jsonPath("$.canUnlink").value(false))
                .andExpect(jsonPath("$.removedLinks[0].docNo").value("INV/26-27/000301"))
                .andExpect(jsonPath("$.removedLinks[0].reason").value("Picked the wrong bill"))
                .andExpect(jsonPath("$.removedLinks[0].removedByName").isNotEmpty());
        assertThat(audits(owner, rx, "Took a prescription off a sale")).isEqualTo(1);
        mvc.perform(link(rx, owner, right, "\"3\"")).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedInvoice.docNo").value("INV/26-27/000302")).andExpect(jsonPath("$.removedLinks.length()").value(1));

        // A register entry the sale wrote itself has no link time: it stays with its sale.
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("update prescription set linked_at = null where id = ?", rx));
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", owner.bearer())).andExpect(jsonPath("$.canUnlink").value(false));
        mvc.perform(unlink(rx, owner.bearer(), "Wrong bill", "\"4\"")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PRESCRIPTION_LINK_PERMANENT"));
    }

    @Test
    void twoSalesAtOnceLinkOnlyOne() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rxb-race", "prescription-terms");
        UUID branch = branch(owner);
        UUID rx = capture(owner, branch, false);
        UUID first = invoice(owner, branch, "INV/26-27/000401", "POSTED");
        UUID second = invoice(owner, branch, "INV/26-27/000402", "POSTED");
        Callable<Integer> a = () -> mvc.perform(link(rx, owner, first, "\"1\"")).andReturn().getResponse().getStatus();
        Callable<Integer> b = () -> mvc.perform(link(rx, owner, second, "\"1\"")).andReturn().getResponse().getStatus();
        List<Integer> answers = new java.util.ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (var answer : pool.invokeAll(List.of(a, b))) {
                answers.add(answer.get());
            }
        }
        assertThat(answers).containsExactlyInAnyOrder(200, 409);
        assertThat(audits(owner, rx, "Linked a prescription to a sale")).isEqualTo(1);
        mvc.perform(get(BASE + "/" + rx + "/billing").header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void theListFiltersCountsFilesAndShowsTheLegalHold() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rxb-list", "prescription-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "rxb-list-b", "prescription-terms");
        UUID branch = branch(owner);
        UUID linked = capture(owner, branch, true);
        UUID plain = capture(owner, branch, false);
        mvc.perform(link(linked, owner, invoice(owner, branch, "INV/26-27/000501", "POSTED"), "\"1\"")).andExpect(status().isOk());
        byte[] pdf = "%PDF-1.7 synthetic".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (int i = 0; i < 2; i++) {
            mvc.perform(multipart(BASE + "/" + linked + "/attachments").file(new MockMultipartFile("file", "x.pdf", "application/pdf", pdf))
                    .header("Authorization", owner.bearer())).andExpect(status().isCreated());
        }

        mvc.perform(list(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.legalHold").value(false));
        mvc.perform(list(owner).param("q", "rx-syn").param("schedule", "h")).andExpect(jsonPath("$.totalItems").value(2));
        mvc.perform(list(owner).param("q", "000501")).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(linked.toString())).andExpect(jsonPath("$.items[0].attachments").value(2));
        mvc.perform(list(owner).param("q", "%%")).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(list(owner).param("schedule", "X")).andExpect(jsonPath("$.totalItems").value(0));
        // Neither has a prescription date, so a date filter leaves both out.
        mvc.perform(list(owner).param("from", "2020-01-01")).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(list(owner).param("size", "1").param("page", "1")).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(list(other)).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(BASE + "/" + plain).param("purpose", "DISPENSING").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.patientName").value("Synthetic Patient")).andExpect(jsonPath("$.attachments.length()").value(0));

        for (boolean hold : new boolean[] {true, true, false}) {
            mvc.perform(put(BASE + "/policy/legal-hold").header("Authorization", owner.bearer()).contentType(JSON)
                    .content("{\"legalHold\":" + hold + "}")).andExpect(status().isOk()).andExpect(jsonPath("$.legalHold").value(hold));
            mvc.perform(list(owner)).andExpect(jsonPath("$.legalHold").value(hold));
        }
        // Setting it to what it already is changes nothing.
        assertThat(audits(owner, owner.tenantId(), "Changed the tenant prescription legal hold")).isEqualTo(2);
        mvc.perform(get(BASE + "/policy").header("Authorization", other.bearer())).andExpect(jsonPath("$.legalHold").value(false));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder list(SignedUp who) {
        return get(BASE).param("purpose", "DISPENSING").header("Authorization", who.bearer());
    }

    private int audits(SignedUp owner, UUID rx, String summary) {
        Integer n = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and entity_id = ? and summary = ?", Integer.class,
                owner.tenantId(), rx.toString(), summary));
        return n == null ? 0 : n;
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder link(UUID rx, SignedUp who, UUID invoice, String ifMatch) {
        return link(rx, who.bearer(), invoice, ifMatch);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder link(UUID rx, String bearer, UUID invoice, String ifMatch) {
        return post(BASE + "/" + rx + "/invoice-link").header("Authorization", bearer).header("If-Match", ifMatch)
                .contentType(JSON).content("{\"invoiceId\":\"" + invoice + "\"}");
    }

    private UUID capture(SignedUp owner, UUID branch, boolean withLine) throws Exception {
        String lines = withLine ? ",\"patientAddress\":\"7 Synthetic Lane\",\"lines\":[{\"drugName\":\"Synthetic Tablet\",\"quantity\":10,\"manufacturer\":\"Synthetic Maker\",\"batchNo\":\"B-TEST-1\",\"expiryDate\":\"2027-12-31\"}]" : "";
        String created = mvc.perform(post(BASE).header("Authorization", owner.bearer()).contentType(JSON)
                .content("{\"branchId\":\"" + branch + "\",\"schedule\":\"H\",\"rxNumber\":\"RX-SYN-1\",\"patientName\":\"Synthetic Patient\"" + lines + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(created, "$.id"));
    }

    private AppUser staff(SignedUp owner, String role) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                UUID.randomUUID() + "@staff.test", passwordEncoder.encode(PASSWORD), "Synthetic " + role, Set.of(role), Instant.now())));
    }

    private void assign(SignedUp owner, AppUser user, UUID branch) {
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())", user.getId(), owner.tenantId(), branch));
    }

    private String bearerFor(AppUser user) throws Exception {
        String res = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    private UUID otherBranch(SignedUp owner) {
        UUID branch = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                select ?, tenant_id, company_id, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now()
                  from branch where tenant_id = ? limit 1""", branch, owner.tenantId()));
        return branch;
    }

    private UUID invoice(SignedUp who, UUID branch, String docNo, String status) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            UUID company = jdbc.queryForObject("select company_id from branch where id = ?", UUID.class, branch);
            UUID fy = jdbc.query("select id from financial_year where company_id = ? limit 1", rs -> rs.next() ? rs.getObject(1, UUID.class) : null, company);
            if (fy == null) {
                fy = Uuids.v7();
                jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())", fy, who.tenantId(), company);
            }
            String postedAt = "DRAFT".equals(status) ? "null" : "now()";
            String cancelled = "CANCELLED".equals(status) ? ", cancelled_at, cancel_reason" : "";
            String cancelledVals = "CANCELLED".equals(status) ? ", now(), 'Synthetic test cancel'" : "";
            jdbc.update("""
                    insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, status, posted_at, created_at, updated_at%s)
                    values (?, ?, ?, ?, ?, ?, '2026-12-01', ?, %s, now(), now()%s)""".formatted(cancelled, postedAt, cancelledVals),
                    id, who.tenantId(), branch, company, fy, docNo, status);
            return null;
        });
        return id;
    }

    private UUID branch(SignedUp owner) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Synthetic Test Pharmacy', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())
                    """, company, owner.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())
                    """, branch, owner.tenantId(), company);
            return null;
        });
        return branch;
    }
}
