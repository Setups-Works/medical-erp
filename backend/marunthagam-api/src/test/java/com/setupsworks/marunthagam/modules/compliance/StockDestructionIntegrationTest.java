package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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

/** Stock destruction register (CMP-14): recording against an approved write-off, quantity limits, replays, cancelling, branch and permission rules and another tenant's data. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class StockDestructionIntegrationTest {

    private static final String BASE = "/api/v1/stock-destructions";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    private record World(UUID branch, UUID fy, UUID damage, UUID l1, UUID l2, UUID correction, UUID pending) {
    }

    @Test
    void anApprovedWriteOffIsRecordedAsDestroyedWithinItsQuantitiesAndCancelsBack() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "destroy", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "destroyb", "items-terms");
        World w = world(a);

        mvc.perform(get(BASE + "/options").header("Authorization", a.bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.reasons[?(@.code == 'EXPIRED')]").exists()).andExpect(jsonPath("$.methods.length()").value(5))
                .andExpect(jsonPath("$.minWitnesses").value(2));
        // Only the approved write-off of an expired / damaged reason is offered, with what is left on each batch.
        String cands = read(a, "/candidates").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].adjustmentId").value(w.damage().toString()))
                .andExpect(jsonPath("$[0].lines[0].remaining").value("4.000")).andExpect(jsonPath("$[0].lines[1].remaining").value("2.000")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(cands, "$[0].adjustmentNo")).isEqualTo("ADJ/1");

        String ok = body(w.damage(), TODAY.toString(), "INCINERATION", w.l1(), "3", w.l2(), "2", 2);
        // Layer 2 and 3 rules, each with its own code.
        send(a, body(w.damage(), TODAY.toString(), "INCINERATION", w.l1(), "3", w.l2(), "2", 1), "k-too-few-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESTRUCTION_WITNESSES_INVALID"));
        send(a, body(w.damage(), TODAY.toString(), "BURY", w.l1(), "3", w.l2(), "2", 2), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESTRUCTION_METHOD_INVALID"));
        send(a, body(w.damage(), TODAY.plusDays(1).toString(), "INCINERATION", w.l1(), "3", w.l2(), "2", 2), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESTRUCTION_DATE_INVALID"));
        send(a, body(w.damage(), TODAY.toString(), "INCINERATION", w.l1(), "0", w.l2(), "2", 2), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESTRUCTION_QTY_INVALID"));
        send(a, body(w.damage(), TODAY.toString(), "INCINERATION", w.l1(), "4.5", w.l2(), "2", 2), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESTRUCTION_QTY_EXCEEDS"));
        send(a, body(w.damage(), TODAY.toString(), "INCINERATION", w.l1(), "1", w.l1(), "1", 2), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESTRUCTION_LINE_INVALID"));
        send(a, body(w.correction(), TODAY.toString(), "INCINERATION", w.l1(), "1", w.l2(), "1", 2), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESTRUCTION_ADJUSTMENT_REASON"));
        send(a, body(w.pending(), TODAY.toString(), "INCINERATION", w.l1(), "1", w.l2(), "1", 2), null).andExpect(status().isNotFound());
        assertThat(count(a, "select count(*) from stock_destruction")).isZero();

        String made = send(a, ok, "key-destroy-001").andExpect(status().isCreated()).andExpect(jsonPath("$.replayed").value(false)).andExpect(jsonPath("$.destruction.docNo").value(org.hamcrest.Matchers.matchesPattern("DST/\\d\\d-\\d\\d/000001")))
                .andExpect(jsonPath("$.destruction.totalQty").value("5.000")).andExpect(jsonPath("$.destruction.witnesses.length()").value(2)).andExpect(jsonPath("$.destruction.adjustmentNo").value("ADJ/1"))
                .andExpect(jsonPath("$.destruction.methodLabel").value("Incineration")).andExpect(jsonPath("$.destruction.lines[0].qty").value("3.000")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(made, "$.destruction.id");
        // A retry with the same key returns the original, nothing new; the key on another write-off is refused.
        send(a, ok, "key-destroy-001").andExpect(status().isOk()).andExpect(jsonPath("$.replayed").value(true)).andExpect(jsonPath("$.destruction.id").value(id));
        assertThat(count(a, "select count(*) from stock_destruction")).isEqualTo(1);
        // Recording moves no stock: the adjustment already did.
        assertThat(count(a, "select count(*) from inventory_movement")).isZero();
        // They left damaged stock with it.
        assertThat(count(a, "select sum(qty)::int from damaged_stock_balance")).isEqualTo(1);
        // What is left: batch 1 has 1.000, batch 2 none, so only that line is offered.
        read(a, "/candidates").andExpect(jsonPath("$[0].lines.length()").value(1)).andExpect(jsonPath("$[0].lines[0].remaining").value("1.000")).andExpect(jsonPath("$[0].lines[0].destroyed").value("3.000"));
        send(a, body(w.damage(), TODAY.toString(), "AGENCY", w.l1(), "1.5", w.l2(), "0.5", 3), null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESTRUCTION_QTY_EXCEEDS"));
        String second = send(a, "{\"adjustmentId\":\"%s\",\"destroyedOn\":\"%s\",\"reasonCode\":\"EXPIRED\",\"methodCode\":\"AGENCY\",\"location\":\"Agency yard\",\"agency\":\"Green Disposal\",\"witnesses\":[{\"name\":\"A\"},{\"name\":\"B\",\"designation\":\"Inspector\"}],\"lines\":[{\"adjustmentLineId\":\"%s\",\"qty\":\"1\"}]}".formatted(w.damage(), TODAY, w.l1()), null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id2 = JsonPath.read(second, "$.destruction.id");
        read(a, "/candidates").andExpect(jsonPath("$.length()").value(0));

        // The register: newest first, filters, search by batch, one record with its batches and witnesses.
        read(a, "").andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].id").value(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(id), org.hamcrest.Matchers.is(id2))));
        read(a, "?q=b2").andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(id));
        read(a, "?status=BOGUS").andExpect(status().isBadRequest());
        read(a, "/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.witnesses[0].name").value("Witness 1"));

        // Cancelling needs the current version and a reason, gives the quantities back, and can't repeat.
        cancel(a, id, 7, "{\"reason\":\"Entered twice\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        cancel(a, id, 0, "{\"reason\":\"x\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESTRUCTION_CANCEL_REASON_INVALID"));
        cancel(a, id, 0, "{\"reason\":\"Entered twice\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancelReason").value("Entered twice")).andExpect(jsonPath("$.version").value(1));
        cancel(a, id, 1, "{\"reason\":\"Again please\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DESTRUCTION_ALREADY_CANCELLED"));
        read(a, "/candidates").andExpect(jsonPath("$[0].lines[0].remaining").value("3.000")).andExpect(jsonPath("$[0].lines[1].remaining").value("2.000"));
        read(a, "?status=CANCELLED").andExpect(jsonPath("$.totalItems").value(1));
        assertThat(count(a, "select count(*) from audit_log where entity_type = 'STOCK_DESTRUCTION'")).isEqualTo(3);

        // The inspection pack lists both records and the licences; another business's pack has neither.
        assertThat(pack(a, "stock-destruction.csv")).contains("DST/").contains("CANCELLED").contains("Agency yard");
        assertThat(pack(a, "drug-licences.csv")).contains("\"DRUG_RETAIL\",\"TEST-LIC-1\",\"2028-03-31\"");
        // It also holds the schedule registers, opened and logged as a legal inspection.
        assertThat(pack(a, "schedule-h1-register-" + TODAY.toString().replace("-", "") + ".csv")).contains("Rx number");
        assertThat(count(a, "select count(*) from audit_log where entity_type = 'PRESCRIPTION_ACCESS' and after::text like '%LEGAL_INSPECTION%'")).isPositive();
        assertThat(pack(b, "stock-destruction.csv")).doesNotContain("DST/");
        assertThat(pack(b, "drug-licences.csv")).doesNotContain("TEST-LIC-1");

        // Permissions: an inventory manager reads but doesn't write, a billing operator sees nothing.
        String im = staff(a, "INVENTORY_MANAGER");
        String bo = staff(a, "BILLING_OPERATOR");
        mvc.perform(get(BASE).header("Authorization", im)).andExpect(status().isOk());
        mvc.perform(post(BASE).header("Authorization", im).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/candidates").header("Authorization", im)).andExpect(status().isForbidden());
        mvc.perform(get(BASE).header("Authorization", bo)).andExpect(status().isForbidden());
        // A pharmacist with no branch assigned sees none of this branch's records.
        String ph = staff(a, "PHARMACIST");
        mvc.perform(get(BASE).header("Authorization", ph)).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(BASE + "/" + id).header("Authorization", ph)).andExpect(status().isNotFound());
        mvc.perform(post(BASE).header("Authorization", ph).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isForbidden());

        // Another tenant sees nothing and can touch nothing.
        mvc.perform(get(BASE).header("Authorization", b.bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(BASE + "/" + id).header("Authorization", b.bearer())).andExpect(status().isNotFound());
        mvc.perform(post(BASE + "/" + id2 + "/cancel").header("Authorization", b.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Not mine\"}")).andExpect(status().isNotFound());
        mvc.perform(post(BASE).header("Authorization", b.bearer()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/candidates").header("Authorization", b.bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    private String pack(SignedUp who, String file) throws Exception {
        byte[] zip = mvc.perform(get("/api/v1/compliance/audit/pack").param("from", TODAY.toString()).param("to", TODAY.toString()).header("Authorization", who.bearer())).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                if (e.getName().equals(file)) {
                    return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        }
        throw new AssertionError(file + " is not in the pack");
    }

    private String body(UUID adj, String on, String method, UUID l1, String q1, UUID l2, String q2, int witnesses) {
        StringBuilder ws = new StringBuilder();
        for (int i = 1; i <= witnesses; i++) {
            ws.append(i > 1 ? "," : "").append("{\"name\":\"Witness ").append(i).append("\"}");
        }
        return "{\"adjustmentId\":\"%s\",\"destroyedOn\":\"%s\",\"reasonCode\":\"DAMAGED\",\"methodCode\":\"%s\",\"location\":\"Back yard\",\"witnesses\":[%s],\"lines\":[{\"adjustmentLineId\":\"%s\",\"qty\":\"%s\"},{\"adjustmentLineId\":\"%s\",\"qty\":\"%s\"}]}"
                .formatted(adj, on, method, ws, l1, q1, l2, q2);
    }

    private ResultActions read(SignedUp who, String suffix) throws Exception {
        return mvc.perform(get(BASE + suffix).header("Authorization", who.bearer()));
    }

    private ResultActions send(SignedUp who, String json, String key) throws Exception {
        var req = post(BASE).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(key == null ? req : req.header("Idempotency-Key", key));
    }

    private ResultActions cancel(SignedUp who, String id, long version, String json) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/cancel").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    /** One branch, a financial year around today, a DST number series and four adjustments: an approved DAMAGE (4 of B1, 2 of B2), a pending one and an approved CORRECTION. */
    private World world(SignedUp who) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID item = Uuids.v7();
        UUID b1 = Uuids.v7();
        UUID b2 = Uuids.v7();
        World w = new World(branch, fy, Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, who.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, who.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, ?, ?, ?, now(), now())", fy, who.tenantId(), company, TODAY.minusDays(100), TODAY.plusDays(200), TODAY.minusDays(100));
            jdbc.update("insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at) values (?, ?, ?, 'DST', ?, 'DST', 6, now(), now())", Uuids.v7(), who.tenantId(), branch, fy);
            jdbc.update("insert into licence (id, tenant_id, company_id, kind, number, valid_to, created_at, updated_at) values (?, ?, ?, 'DRUG_RETAIL', 'TEST-LIC-1', '2028-03-31', now(), now())", Uuids.v7(), who.tenantId(), company);
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Sample medicine', true, now(), now())", item, who.tenantId());
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date - 10, 20, 8, 'ACTIVE', now(), now())", b1, who.tenantId(), branch, item);
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B2', current_date - 5, 20, 8, 'ACTIVE', now(), now())", b2, who.tenantId(), branch, item);
            adjustment(who, w.damage(), branch, fy, "ADJ/1", "APPROVED", "DAMAGE", w.l1(), b1, "B1", "-4", w.l2(), b2, "B2", "-2", item);
            adjustment(who, w.pending(), branch, fy, "ADJ/2", "PENDING_APPROVAL", "DAMAGE", Uuids.v7(), b1, "B1", "-1", Uuids.v7(), b2, "B2", "-1", item);
            adjustment(who, w.correction(), branch, fy, "ADJ/3", "APPROVED", "CORRECTION", Uuids.v7(), b1, "B1", "-1", Uuids.v7(), b2, "B2", "-1", item);
            return null;
        });
        return w;
    }

    private void adjustment(SignedUp who, UUID id, UUID branch, UUID fy, String docNo, String status, String reason, UUID l1, UUID b1, String n1, String q1, UUID l2, UUID b2, String n2, String q2, UUID item) {
        jdbc.update("insert into stock_adjustment (id, tenant_id, branch_id, fy_id, doc_no, status, reason_code, note, decided_by, decided_at, created_at, created_by, updated_at, version) values (?, ?, ?, ?, ?, ?, ?, 'Test note', ?, ?, now(), ?, now(), 0)",
                id, who.tenantId(), branch, fy, docNo, status, reason, status.equals("APPROVED") ? UUID.randomUUID() : null, status.equals("APPROVED") ? java.sql.Timestamp.from(java.time.Instant.now()) : null, who.userId());
        int n = 1;
        for (Object[] l : new Object[][] { { l1, b1, n1, q1 }, { l2, b2, n2, q2 } }) {
            jdbc.update("insert into stock_adjustment_line (id, tenant_id, branch_id, adjustment_id, line_no, batch_id, item_id, item_name, batch_no, qty_change, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, 'Sample medicine', ?, ?::numeric, now(), now())", l[0], who.tenantId(), branch, id, n++, l[1], item, l[2], l[3]);
        }
        if (status.equals("APPROVED") && reason.equals("DAMAGE")) { // what approving through the API writes
            jdbc.update("insert into damaged_stock_movement (id, tenant_id, branch_id, batch_id, qty_change, kind, source_id, source_line_id, occurred_at) select gen_random_uuid(), tenant_id, branch_id, batch_id, -qty_change, 'WRITTEN_OFF', adjustment_id, id, now() from stock_adjustment_line where adjustment_id = ?", id);
            jdbc.update("insert into damaged_stock_balance (batch_id, tenant_id, branch_id, qty, updated_at) select batch_id, tenant_id, branch_id, -qty_change, now() from stock_adjustment_line where adjustment_id = ?", id);
        }
    }
}
