package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Journal, contra, receipt and payment vouchers (ACX-01): the rules per kind, balance, numbers, idempotent ids, reversal, period lock, templates, cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class JournalVoucherIntegrationTest {

    private static final String BASE = "/api/v1/accounting/journal";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void everyKindFollowsItsRulesAndAVoucherIsOnlyEverReversed() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "journala", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "journalb", "items-terms");
        UUID branch = books(a);
        String today = LocalDate.now(IST).toString();
        for (String type : new String[] { "JNL", "CTR", "RVC", "PVC" }) {
            mvc.perform(post("/api/v1/number-series").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"branchId\":\"%s\",\"docType\":\"%s\",\"fyId\":\"%s\",\"prefix\":\"%s\",\"padding\":5}".formatted(branch, type, fy.get(), type))).andExpect(status().isCreated());
        }
        call(get("/api/v1/accounting/chart"), a).andExpect(status().isOk());
        UUID customer = party(a, "CUSTOMER", "Asha Medicals");
        UUID partyLedger = UUID.randomUUID();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("insert into ledger_account (id, tenant_id, code, name, kind, party_id, created_at, updated_at) values (?, ?, 'CUS-1', 'Asha Medicals', 'ASSET', ?, now(), now())", partyLedger, a.tenantId(), customer));

        String options = call(get(BASE + "/options"), a).andExpect(status().isOk()).andExpect(jsonPath("$.kinds.length()").value(4)).andExpect(jsonPath("$.branches.length()").value(1)).andReturn().getResponse().getContentAsString();
        List<String> moneyIds = JsonPath.read(options, "$.ledgers[?(@.money == true)].id");
        assertThat(moneyIds.size()).isGreaterThanOrEqualTo(2);
        assertThat(JsonPath.<List<String>>read(options, "$.ledgers[*].id")).doesNotContain(partyLedger.toString());
        String cash = JsonPath.<List<String>>read(options, "$.ledgers[?(@.money == true && @.name == 'Cash')].id").getFirst();
        String bank = moneyIds.stream().filter(x -> !x.equals(cash)).findFirst().orElseThrow();
        List<String> others = JsonPath.read(options, "$.ledgers[?(@.money == false)].id");
        String rent = others.get(0);
        String capital = others.get(1);

        // Journal: no cash or bank, no party ledger, balanced, both sides.
        String j = "{\"id\":\"%s\",\"kind\":\"JOURNAL\",\"date\":\"%s\",\"narration\":\"Provision\",\"reference\":\"JV-1\",\"lines\":[%s,%s]}";
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "500.00"), line(capital, "CR", "500.00")).replace("\"reference\":\"JV-1\",", "")).andExpect(status().isCreated());
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "500.00"), line(cash, "CR", "500.00"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_MONEY_LEDGER"));
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "500.00"), line(partyLedger.toString(), "CR", "500.00"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_PARTY_LEDGER"));
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "500.00"), line(capital, "CR", "400.00"))).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_UNBALANCED"));
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "500.00"), line(rent, "CR", "500.00"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_SAME_LEDGER"));
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "250.00"), line(capital, "DR", "250.00"))).andExpect(status().isUnprocessableEntity());
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "0"), line(capital, "CR", "0"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_AMOUNT_INVALID"));
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "1.234"), line(capital, "CR", "1.234"))).andExpect(status().isBadRequest());
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "XX", "5"), line(capital, "CR", "5"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_SIDE_INVALID"));
        send(a, j.formatted(UUID.randomUUID(), today, line(UUID.randomUUID().toString(), "DR", "5"), line(capital, "CR", "5"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_LEDGER_INVALID"));
        send(a, j.formatted(UUID.randomUUID(), LocalDate.now(IST).plusDays(1), line(rent, "DR", "5"), line(capital, "CR", "5"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_DATE_INVALID"));
        send(a, j.formatted(UUID.randomUUID(), today, line(rent, "DR", "5"), line(capital, "CR", "5")).replace("Provision", " ")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_NARRATION_INVALID"));

        // Contra: one Dr and one Cr, both cash or bank, different ledgers; numbered CTR.
        String contra = "{\"id\":\"%s\",\"kind\":\"CONTRA\",\"date\":\"%s\",\"narration\":\"Cash deposited\",\"lines\":[%s,%s]}";
        UUID contraId = UUID.randomUUID();
        send(a, contra.formatted(UUID.randomUUID(), today, line(bank, "DR", "1000"), line(rent, "CR", "1000"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_CONTRA_INVALID"));
        send(a, contra.formatted(UUID.randomUUID(), today, line(bank, "DR", "1000"), line(bank, "CR", "1000"))).andExpect(status().isBadRequest());
        String made = send(a, contra.formatted(contraId, today, line(bank, "DR", "1000"), line(cash, "CR", "1000"))).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.voucher.docNo").value(org.hamcrest.Matchers.startsWith("CTR")))
                .andExpect(jsonPath("$.voucher.kind").value("CONTRA")).andExpect(jsonPath("$.lines.length()").value(2)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(made, "$.voucher.amount")).isEqualTo("1000.00");
        // The same id and content again returns it; other content is a 409.
        send(a, contra.formatted(contraId, today, line(bank, "DR", "1000"), line(cash, "CR", "1000"))).andExpect(status().isOk()).andExpect(jsonPath("$.voucher.id").value(contraId.toString()));
        send(a, contra.formatted(contraId, today, line(bank, "DR", "900"), line(cash, "CR", "900"))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_ID_REUSED"));
        assertThat(count(a, "select count(*) from journal_entry where id = '" + contraId + "'")).isEqualTo(1);

        // Receipt voucher debits cash / bank and credits other ledgers; payment voucher the reverse.
        String rv = "{\"id\":\"%s\",\"kind\":\"RECEIPT\",\"date\":\"%s\",\"narration\":\"Rent received\",\"lines\":[%s,%s]}";
        send(a, rv.formatted(UUID.randomUUID(), today, line(rent, "DR", "300"), line(capital, "CR", "300"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_RECEIPT_INVALID"));
        send(a, rv.formatted(UUID.randomUUID(), today, line(cash, "DR", "300"), line(capital, "CR", "300"))).andExpect(status().isCreated()).andExpect(jsonPath("$.voucher.docNo").value(org.hamcrest.Matchers.startsWith("RVC")));
        String pv = rv.replace("RECEIPT", "PAYMENT").replace("Rent received", "Rent paid");
        send(a, pv.formatted(UUID.randomUUID(), today, line(cash, "DR", "300"), line(rent, "CR", "300"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_PAYMENT_INVALID"));
        String paid = send(a, pv.formatted(UUID.randomUUID(), today, line(rent, "DR", "300"), line(cash, "CR", "300"))).andExpect(status().isCreated()).andExpect(jsonPath("$.voucher.docNo").value(org.hamcrest.Matchers.startsWith("PVC"))).andReturn().getResponse().getContentAsString();
        String paidId = JsonPath.read(paid, "$.voucher.id");

        // The books see the vouchers: the trial balance stays balanced, the cash book has the entries.
        assertThat(JsonPath.<Boolean>read(call(get("/api/v1/accounting/trial-balance"), a).andReturn().getResponse().getContentAsString(), "$.balanced")).isTrue();

        // The list, search and detail.
        call(get(BASE), a).andExpect(jsonPath("$.totalItems").value(4));
        call(get(BASE + "?kind=CONTRA"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=paid"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=a"), a).andExpect(status().isBadRequest());
        call(get(BASE + "?kind=NOPE"), a).andExpect(status().isBadRequest());
        call(get(BASE + "/" + paidId), a).andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(2));

        // Reverse: needs If-Match and a reason; a mirror voucher posts; twice is refused.
        mvc.perform(post(BASE + "/" + paidId + "/reverse").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isPreconditionRequired());
        reverse(a, paidId, 9, "{\"reason\":\"x\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        reverse(a, paidId, 0, "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        reverse(a, paidId, 0, "{\"reason\":\"Paid to the wrong landlord\"}").andExpect(status().isOk()).andExpect(jsonPath("$.voucher.status").value("REVERSED")).andExpect(jsonPath("$.reverseReason").value("Paid to the wrong landlord"));
        reverse(a, paidId, 1, "{\"reason\":\"again\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_ALREADY_REVERSED"));
        assertThat(count(a, "select count(*) from voucher where source_id = '" + paidId + "'")).isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(call(get("/api/v1/accounting/trial-balance"), a).andReturn().getResponse().getContentAsString(), "$.balanced")).isTrue();

        // A locked period refuses posting into it.
        UUID company = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject("select id from company limit 1", UUID.class));
        mvc.perform(post("/api/v1/period-locks").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"companyId\":\"%s\",\"fromDate\":\"%s\",\"toDate\":\"%s\"}".formatted(company, LocalDate.now(IST).minusDays(30), LocalDate.now(IST).minusDays(10))))
                .andExpect(status().isCreated());
        send(a, j.formatted(UUID.randomUUID(), LocalDate.now(IST).minusDays(15), line(rent, "DR", "5"), line(capital, "CR", "5")).replace("\"reference\":\"JV-1\",", "")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PERIOD_LOCKED"));
        assertThat(count(a, "select count(*) from journal_entry")).isEqualTo(4);

        // Narration templates: add, validate, unique name, change and switch off; the options list only the active ones.
        String t = "{\"kind\":\"JOURNAL\",\"name\":\"Month-end provision\",\"text\":\"Provision for expenses of the month\"}";
        String added = send(a, BASE + "/templates", t).andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true)).andReturn().getResponse().getContentAsString();
        send(a, BASE + "/templates", t).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_TEMPLATE_NAME_TAKEN"));
        send(a, BASE + "/templates", t.replace("Month-end provision", " ")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_TEMPLATE_NAME_INVALID"));
        send(a, BASE + "/templates", t.replace("Provision for expenses of the month", "").replace("Month-end provision", "Other")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_TEMPLATE_TEXT_INVALID"));
        send(a, BASE + "/templates", t.replace("JOURNAL", "NOPE").replace("Month-end provision", "Odd")).andExpect(status().isBadRequest());
        call(get(BASE + "/options"), a).andExpect(jsonPath("$.templates.length()").value(1));
        String tid = JsonPath.read(added, "$.id");
        mvc.perform(put(BASE + "/templates/" + tid).header("Authorization", a.bearer()).header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"JOURNAL\",\"name\":\"Month-end provision\",\"text\":\"Provision\",\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(BASE + "/options"), a).andExpect(jsonPath("$.templates.length()").value(0));
        call(get(BASE + "/templates"), a).andExpect(jsonPath("$.length()").value(1));

        // Another business sees and changes nothing.
        call(get(BASE), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/" + paidId), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNTING_JOURNAL_NOT_FOUND"));
        reverse(b, contraId.toString(), 0, "{\"reason\":\"x\"}").andExpect(status().isNotFound());
        call(get(BASE + "/templates"), b).andExpect(jsonPath("$.length()").value(0));
        send(b, contra.formatted(UUID.randomUUID(), today, line(bank, "DR", "1"), line(cash, "CR", "1"))).andExpect(status().isBadRequest());
    }

    private final java.util.concurrent.atomic.AtomicReference<UUID> fy = new java.util.concurrent.atomic.AtomicReference<>();

    private UUID books(SignedUp who) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        UUID year = Uuids.v7();
        fy.set(year);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    company, who.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    branch, who.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, current_date - 300, current_date + 300, current_date - 300, now(), now())", year, who.tenantId(), company);
            return null;
        });
        return branch;
    }

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, ?, ?, true, ?, ?)", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private static String line(String ledger, String side, String amount) {
        return "{\"ledgerId\":\"%s\",\"side\":\"%s\",\"amount\":\"%s\"}".formatted(ledger, side, amount);
    }

    private ResultActions send(SignedUp who, String json) throws Exception {
        return send(who, BASE, json);
    }

    private ResultActions send(SignedUp who, String url, String json) throws Exception {
        return mvc.perform(post(url).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions reverse(SignedUp who, String id, long version, String json) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
