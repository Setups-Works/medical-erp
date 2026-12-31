package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.service.PostingRuleService;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.CreditNoteCancelled;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.CreditNotePosted;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.DebitNoteCancelled;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.DebitNotePosted;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Posting rules (ACX-17) and the return vouchers (ACC-04): defaults, own effective-dated rules, refusal when no rule applies, validation, audit, permissions, cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class PostingRulesIntegrationTest {

    private static final String BASE = "/api/v1/accounting/posting-rules";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PostingRuleService rules;
    @Autowired
    ApplicationEventPublisher events;
    @Autowired
    PlatformTransactionManager tx;

    @Test
    void defaultsOwnRulesFromADateAndARefusalWhenNoneApplies() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "posta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "postb", "items-terms");
        LocalDate today = LocalDate.now(IST);
        // The defaults reproduce the engine as it was.
        String list = call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.events.length()").value(13)).andExpect(jsonPath("$.events[12].event").value("BRANCH_TRANSFER")).andExpect(jsonPath("$.events[0].event").value("SALE"))
                .andExpect(jsonPath("$.events[0].roles[0].current.ledgerCode").value("SALES")).andExpect(jsonPath("$.events[0].roles[0].current.own").value(false)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<List<Object>>>read(list, "$.events[?(@.event == 'RECEIPT')].roles").getFirst()).isEmpty();
        assertThat(JsonPath.<List<String>>read(list, "$.ledgers[*].code")).contains("PURCHASE_RETURN", "SALES");

        // Validation.
        add(a, "PURCHASE", "NOPE", "PURCHASE_RETURN", today).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_ROLE_INVALID"));
        add(a, "PURCHASE", "PURCHASE", "NOT_A_LEDGER", today).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_LEDGER_INVALID"));
        add(a, "PURCHASE", "PURCHASE", "OUTPUT_CGST", today).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_LEDGER_KIND"));
        add(a, "PURCHASE", "PURCHASE", "PURCHASE_RETURN", today.minusDays(1)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_DATE_PAST"));
        add(a, "PURCHASE", "PURCHASE", "PURCHASE_RETURN", today.plusDays(400)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_DATE_FAR"));

        // From today the purchase's taxable value posts to Purchase Return; yesterday and the default are unchanged for other businesses; a later rule waits for its day.
        UUID owner = a.userId();
        assertThat(code(a, "PURCHASE", "PURCHASE", today)).isEqualTo("PURCHASE");
        add(a, "PURCHASE", "PURCHASE", "PURCHASE_RETURN", today).andExpect(status().isOk()).andExpect(jsonPath("$.events[?(@.event == 'PURCHASE')].roles[0].current.ledgerCode").value("PURCHASE_RETURN"))
                .andExpect(jsonPath("$.events[?(@.event == 'PURCHASE')].roles[0].current.own").value(true));
        assertThat(code(a, "PURCHASE", "PURCHASE", today)).isEqualTo("PURCHASE_RETURN");
        assertThat(code(a, "PURCHASE", "PURCHASE", today.minusDays(1))).isEqualTo("PURCHASE");
        assertThat(code(b, "PURCHASE", "PURCHASE", today)).isEqualTo("PURCHASE");
        add(a, "PURCHASE", "PURCHASE", "PURCHASE_RETURN", today).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_DATE_TAKEN"));
        String later = add(a, "PURCHASE", "PURCHASE", "PURCHASE", today.plusDays(10)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(code(a, "PURCHASE", "PURCHASE", today.plusDays(9))).isEqualTo("PURCHASE_RETURN");
        assertThat(code(a, "PURCHASE", "PURCHASE", today.plusDays(10))).isEqualTo("PURCHASE");
        String comingId = JsonPath.<List<String>>read(later, "$.events[?(@.event == 'PURCHASE')].roles[0].upcoming[0].id").getFirst();
        // A started rule stays; a coming one can be removed; another business can't touch it; a missing one is a 404.
        call(delete(BASE + "/" + comingId), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_RULE_NOT_FOUND"));
        call(delete(BASE + "/" + comingId), a).andExpect(status().isOk());
        assertThat(code(a, "PURCHASE", "PURCHASE", today.plusDays(10))).isEqualTo("PURCHASE_RETURN");
        String started = jdbcString(a, "select id::text from posting_rule where tenant_id = '" + a.tenantId() + "' and effective_from = '" + today + "' limit 1");
        call(delete(BASE + "/" + started), a).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_POSTING_RULE_STARTED"));
        assertThat(jdbcString(a, "select count(*)::text from audit_log where entity_type = 'POSTING_RULE'")).isNotEqualTo("0");

        // No rule, no posting: refused with a code, never guessed.
        assertThatThrownBy(() -> TenantContext.callAs(a.tenantId(), owner, () -> rules.code(a.tenantId(), "PURCHASE", "NO_SUCH_PART", today))).isInstanceOf(MarunthagamException.class)
                .extracting(e -> ((MarunthagamException) e).code()).isEqualTo("ACCOUNTING_POSTING_RULE_MISSING");
        // Permission: reading and changing need their permissions.
        call(get(BASE), CrossTenantSupport.signUp(mvc, "postc", "items-terms")).andExpect(status().isOk());
    }

    @Test
    void creditAndDebitNotesPostBalancedVouchersFromTheRulesAndCancelByMirror() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "postnotes", "items-terms");
        LocalDate today = LocalDate.now(IST);
        UUID supplier = party(a, "SUPPLIER", "Sample Distributors");
        UUID note = UUID.randomUUID();
        UUID debit = UUID.randomUUID();
        TransactionTemplate t = new TransactionTemplate(tx);
        // A refunded credit note: Dr Sales Return 100, Dr Output CGST 9, Dr Output SGST 9, Dr round off 0.20 ... Cr Cash 118.20.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> t.execute(s -> {
            events.publishEvent(new CreditNotePosted(a.tenantId(), null, note, "CN/1", today, null, null, new BigDecimal("100.00"), new BigDecimal("9.00"), new BigDecimal("9.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                    new BigDecimal("0.20"), new BigDecimal("118.20"), "REFUND", false));
            return null;
        }));
        assertThat(sum(a, "CREDIT_NOTE", note, "DR")).isEqualByComparingTo("118.20");
        assertThat(sum(a, "CREDIT_NOTE", note, "CR")).isEqualByComparingTo("118.20");
        // Publishing it again adds nothing (one voucher per document).
        TenantContext.callAs(a.tenantId(), a.userId(), () -> t.execute(s -> {
            events.publishEvent(new CreditNotePosted(a.tenantId(), null, note, "CN/1", today, null, null, new BigDecimal("100.00"), new BigDecimal("9.00"), new BigDecimal("9.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                    new BigDecimal("0.20"), new BigDecimal("118.20"), "REFUND", false));
            return null;
        }));
        assertThat(jdbcString(a, "select count(*)::text from voucher where source_id = '" + note + "'")).isEqualTo("1");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> t.execute(s -> {
            events.publishEvent(new CreditNoteCancelled(a.tenantId(), null, note, "CN/1", today, false));
            return null;
        }));
        assertThat(jdbcString(a, "select count(*)::text from voucher where source_id = '" + note + "'")).isEqualTo("2");
        // A debit note: Dr the supplier 59.00, Cr Purchase Return 50, Cr Input CGST 4.50, Cr Input SGST 4.50.
        TenantContext.callAs(a.tenantId(), a.userId(), () -> t.execute(s -> {
            events.publishEvent(new DebitNotePosted(a.tenantId(), null, debit, "DN/1", today, supplier, new BigDecimal("50.00"), new BigDecimal("4.50"), new BigDecimal("4.50"), BigDecimal.ZERO, BigDecimal.ZERO,
                    new BigDecimal("59.00"), false, true));
            return null;
        }));
        assertThat(sum(a, "DEBIT_NOTE", debit, "DR")).isEqualByComparingTo("59.00");
        assertThat(sum(a, "DEBIT_NOTE", debit, "CR")).isEqualByComparingTo("59.00");
        // A rule from today moves the debit note's taxable value to Purchase; a note dated before it keeps the old ledger. (Rule given through the API.)
        add(a, "PURCHASE_RETURN", "PURCHASE_RETURN", "PURCHASE", today).andExpect(status().isOk());
        UUID debit2 = UUID.randomUUID();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> t.execute(s -> {
            events.publishEvent(new DebitNotePosted(a.tenantId(), null, debit2, "DN/2", today, supplier, new BigDecimal("10.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("10.00"), false, true));
            return null;
        }));
        assertThat(jdbcString(a, "select a.system_code from voucher_entry e join voucher v on v.id = e.voucher_id join ledger_account a on a.id = e.ledger_id where v.source_id = '" + debit2 + "' and e.side = 'CR'")).isEqualTo("PURCHASE");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> t.execute(s -> {
            events.publishEvent(new DebitNoteCancelled(a.tenantId(), null, debit2, "DN/2", today, false));
            return null;
        }));
        assertThat(jdbcString(a, "select count(*)::text from voucher where source_id = '" + debit2 + "'")).isEqualTo("2");
    }

    private BigDecimal sum(SignedUp who, String source, UUID id, String side) {
        return new BigDecimal(jdbcString(who, "select coalesce(sum(e.amount), 0)::text from voucher_entry e join voucher v on v.id = e.voucher_id where v.source_type = '" + source + "' and v.source_id = '" + id
                + "' and v.voucher_type not like '%_REVERSAL' and e.side = '" + side + "'"));
    }

    private String code(SignedUp who, String event, String role, LocalDate on) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> rules.code(who.tenantId(), event, role, on));
    }

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, ?, ?, true, ?, ?)", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private String jdbcString(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, String.class));
    }

    private ResultActions add(SignedUp who, String event, String role, String ledger, LocalDate from) throws Exception {
        return call(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"event\":\"%s\",\"role\":\"%s\",\"ledgerCode\":\"%s\",\"effectiveFrom\":\"%s\"}".formatted(event, role, ledger, from)), who);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
