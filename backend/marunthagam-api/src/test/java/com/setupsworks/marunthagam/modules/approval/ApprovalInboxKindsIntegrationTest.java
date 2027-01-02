package com.setupsworks.marunthagam.modules.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
 * The stock adjustment and credit-limit override kinds of PLT-19: a waiting adjustment shows in the inbox and is decided there exactly as on its own page (the ledger moves with the approval),
 * deciding it on its page closes the request, a credit override is asked for and granted only by an approval, with its rules, permissions and cross-tenant. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class ApprovalInboxKindsIntegrationTest {

    private static final String BASE = "/api/v1/approvals";
    private static final String ADJ = "/api/v1/stock-adjustments";
    private static final String CREDIT = "/api/v1/credit/customers";
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void stockAdjustmentsAreDecidedInTheInboxAndOnTheirOwnPageAndACreditOverrideIsGrantedByAnApproval() throws Exception {
        SignedUp o = CrossTenantSupport.signUp(mvc, "inboxkinds", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "inboxkindsb", "items-terms");
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID item = Uuids.v7();
        UUID batch = Uuids.v7();
        UUID customer = Uuids.v7();
        TenantContext.callAs(o.tenantId(), o.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, o.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, o.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, current_date - 100, current_date + 200, current_date - 100, now(), now())", fy, o.tenantId(), company);
            jdbc.update("insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, created_at, updated_at) values (?, ?, ?, 'ADJ', ?, 'ADJ', 6, now(), now())", Uuids.v7(), o.tenantId(), branch, fy);
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Sample medicine', true, now(), now())", item, o.tenantId());
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 400, 20, 8, 'ACTIVE', now(), now())", batch, o.tenantId(), branch, item);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 10, now(), now())", batch, o.tenantId(), branch);
            jdbc.update("insert into party (id, tenant_id, party_type, name, credit_limit, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Asha Customer', 1000, true, now(), now())", customer, o.tenantId());
            return null;
        });
        String pharmacist = staff(o, "PHARMACIST", branch);
        String billing = staff(o, "BILLING_OPERATOR", branch);

        // A waiting adjustment is in the inbox with its units; the writer cannot decide it there.
        String a1 = adjustment(pharmacist, batch, "-4");
        String r1 = JsonPath.read(inbox(o, "?type=STOCK_ADJUSTMENT").andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].status").value("PENDING")).andExpect(jsonPath("$.items[0].amount").value("4.00"))
                .andReturn().getResponse().getContentAsString(), "$.items[0].id");
        decide(pharmacist, r1, "approve", 0, "ok").andExpect(status().isForbidden());
        // Rejecting needs a reason; rejecting there rejects the adjustment and leaves the stock alone.
        decide(o.bearer(), r1, "reject", 0, "").andExpect(status().isBadRequest());
        decide(o.bearer(), r1, "reject", 0, "Count the shelf first").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(text(o, "select status from stock_adjustment where id = '" + a1 + "'")).isEqualTo("REJECTED");
        assertThat(qty(o, batch)).isEqualByComparingTo("10");

        // Approving there moves the ledger in the same transaction.
        String a2 = adjustment(pharmacist, batch, "-4");
        String r2 = requestOf(o, a2);
        decide(o.bearer(), r2, "approve", 0, "Checked").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(text(o, "select status from stock_adjustment where id = '" + a2 + "'")).isEqualTo("APPROVED");
        assertThat(qty(o, batch)).isEqualByComparingTo("6");
        assertThat(count(o, "select count(*) from inventory_movement where source_id = '" + a2 + "'")).isEqualTo(1);
        decide(o.bearer(), r2, "approve", 1, "again").andExpect(status().isConflict());

        // Deciding on the adjustment page closes the request in the inbox; so does the writer withdrawing it.
        String a3 = adjustment(pharmacist, batch, "-1");
        String r3 = requestOf(o, a3);
        mvc.perform(post(ADJ + "/" + a3 + "/approve").header("Authorization", o.bearer()).header("If-Match", "\"0\"")).andExpect(status().isOk());
        inbox(o, "/" + r3).andExpect(jsonPath("$.status").value("APPROVED"));
        String a4 = adjustment(pharmacist, batch, "-1");
        String r4 = requestOf(o, a4);
        mvc.perform(post(ADJ + "/" + a4 + "/cancel").header("Authorization", pharmacist).header("If-Match", "\"0\"")).andExpect(status().isOk());
        inbox(o, "/" + r4).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(qty(o, batch)).isEqualByComparingTo("5");

        // Credit override: ask (rules), one waiting request, a manager's approval grants it, the asker cannot decide it.
        ask(billing, customer, "{\"amount\":\"0\",\"note\":\"Regular customer\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID"));
        ask(billing, customer, "{\"amount\":\"5000\",\"note\":\"x\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTY_CREDIT_REASON_INVALID"));
        ask(billing, UUID.randomUUID(), "{\"amount\":\"5000\",\"note\":\"Regular customer\"}").andExpect(status().isNotFound());
        String asked = ask(billing, customer, "{\"amount\":\"5000\",\"note\":\"Regular customer\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String rc = JsonPath.read(asked, "$.requestId");
        ask(billing, customer, "{\"amount\":\"6000\",\"note\":\"Regular customer\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTY_CREDIT_OVERRIDE_REQUESTED"));
        inbox(o, "?type=CREDIT_OVERRIDE").andExpect(jsonPath("$.items[0].amount").value("5000.00")).andExpect(jsonPath("$.items[0].entityNo").value("Asha Customer"));
        inbox(o, "/" + rc).andExpect(jsonPath("$.subjectId").value(customer.toString()));
        decide(billing, rc, "approve", 0, "ok").andExpect(status().isForbidden());
        assertThat(count(o, "select count(*) from credit_override")).isZero();
        decide(o.bearer(), rc, "approve", 0, "Known customer").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(count(o, "select count(*) from credit_override where party_id = '" + customer + "' and status = 'ACTIVE' and amount = 5000")).isEqualTo(1);
        // A second ask after the grant is possible once nothing waits; rejecting grants nothing.
        String again = JsonPath.read(ask(billing, customer, "{\"amount\":\"7000\",\"note\":\"Bigger bill\"}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.requestId");
        decide(o.bearer(), again, "reject", 0, "Pay the old bills").andExpect(status().isOk());
        assertThat(count(o, "select count(*) from credit_override")).isEqualTo(1);

        // Another business sees none of it.
        inbox(other, "?type=STOCK_ADJUSTMENT").andExpect(jsonPath("$.items.length()").value(0));
        decide(other.bearer(), r1, "approve", 0, "no").andExpect(status().isNotFound());
        mvc.perform(post(CREDIT + "/" + customer + "/override-requests").header("Authorization", other.bearer()).contentType(JSON).content("{\"amount\":\"5\",\"note\":\"Not mine\"}")).andExpect(status().isNotFound());
    }

    private String adjustment(String bearer, UUID batch, String qty) throws Exception {
        String res = mvc.perform(post(ADJ).header("Authorization", bearer).contentType(JSON).content("{\"reasonCode\":\"DAMAGE\",\"note\":\"Damaged strips\",\"lines\":[{\"batchId\":\"%s\",\"qtyChange\":\"%s\"}]}".formatted(batch, qty)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.id");
    }

    private String requestOf(SignedUp o, String adjustmentId) throws Exception {
        String list = inbox(o, "?type=STOCK_ADJUSTMENT&status=PENDING").andReturn().getResponse().getContentAsString();
        return JsonPath.read(list, "$.items[0].id");
    }

    private ResultActions inbox(SignedUp who, String suffix) throws Exception {
        return mvc.perform(get(BASE + suffix).header("Authorization", who.bearer()));
    }

    private ResultActions decide(String bearer, String id, String verb, int version, String note) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/" + verb).header("Authorization", bearer).header("If-Match", "\"" + version + "\"").contentType(JSON).content("{\"note\":\"%s\"}".formatted(note)));
    }

    private ResultActions ask(String bearer, UUID customer, String json) throws Exception {
        return mvc.perform(post(CREDIT + "/" + customer + "/override-requests").header("Authorization", bearer).contentType(JSON).content(json));
    }

    private long count(SignedUp who, String sql) {
        Number n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Number.class));
        return n == null ? 0 : n.longValue();
    }

    private String text(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, String.class));
    }

    private BigDecimal qty(SignedUp who, UUID batch) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject("select qty from stock_balance where batch_id = ?", BigDecimal.class, batch));
    }

    private String staff(SignedUp owner, String role, UUID branch) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())", user.getId(), owner.tenantId(), branch));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
