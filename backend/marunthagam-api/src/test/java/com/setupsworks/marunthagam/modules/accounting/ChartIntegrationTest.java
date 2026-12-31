package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The default chart of accounts (ACX-11, ACX-15) on PostgreSQL 17: 24 groups and 47 ledgers, once; renamable, never
 * deletable; another business can neither see nor change them. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ChartIntegrationTest {

    private static final String BASE = "/api/v1/accounting";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void everyBusinessGetsTheDefaultChartOnceAndMayRenameButNeverDeleteIt() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "charta", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "chartb", "items-terms");

        String chart = call(get(BASE + "/chart"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.groups.length()").value(24)).andExpect(jsonPath("$.ledgers.length()").value(55))
                .andExpect(jsonPath("$.ledgers[?(@.system == false)]").isEmpty())
                .andReturn().getResponse().getContentAsString();
        // Reading it again writes nothing.
        call(get(BASE + "/chart"), a).andExpect(jsonPath("$.ledgers.length()").value(55));
        assertThat(count(a, "select count(*) from ledger_account")).isEqualTo(55);
        assertThat(count(a, "select count(*) from audit_log where summary = 'Created the default chart of accounts'"))
                .isEqualTo(1);
        assertThat(count(a, "select count(*) from ledger_account where group_id is null")).isZero();

        String cash = JsonPath.<java.util.List<String>>read(chart, "$.ledgers[?(@.name == 'Cash')].id").getFirst();
        String group = JsonPath.<java.util.List<String>>read(chart, "$.groups[?(@.name == 'Cash-in-hand')].id").getFirst();
        rename("/ledgers/" + cash, a, "  Shop   cash ").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Shop cash")).andExpect(jsonPath("$.system").value(true));
        rename("/ledger-groups/" + group, a, "Cash counters").andExpect(status().isOk());
        rename("/ledgers/" + cash, a, "Petty Cash").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_LEDGER_NAME_TAKEN"));
        rename("/ledgers/" + cash, a, " ").andExpect(status().isBadRequest());

        // Another business has its own chart and cannot touch this one.
        call(get(BASE + "/chart"), b).andExpect(jsonPath("$.ledgers[?(@.name == 'Shop cash')]").isEmpty());
        rename("/ledgers/" + cash, b, "Theirs").andExpect(status().isNotFound());
        rename("/ledger-groups/" + group, b, "Theirs").andExpect(status().isNotFound());

        // No endpoint deletes, and the database refuses to.
        assertThatThrownBy(() -> count(a, "with d as (delete from ledger_account where system_code = 'CASH' returning 1) select count(*) from d"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void ownGroupsLedgersAndOpeningBalancesAndALedgerForEveryParty() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "chartc", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "chartd", "items-terms");
        party(a, "SUPPLIER", "Anand Pharma");
        party(a, "RETAILER", "Corner Medicals");
        String chart = call(get(BASE + "/chart"), a).andReturn().getResponse().getContentAsString();
        assertThat(count(a, "select count(*) from ledger_account l join ledger_group g on g.id = l.group_id "
                + "where l.name = 'Anand Pharma' and g.system_code = 'SUNDRY_CREDITORS'")).isEqualTo(1);
        assertThat(count(a, "select count(*) from ledger_account l join ledger_group g on g.id = l.group_id "
                + "where l.name = 'Corner Medicals' and g.system_code = 'SUNDRY_DEBTORS'")).isEqualTo(1);

        String banks = JsonPath.<java.util.List<String>>read(chart, "$.groups[?(@.name == 'Bank Accounts')].id").getFirst();
        String made = send(post(BASE + "/ledger-groups"), a, "{\"parentId\":\"" + banks + "\",\"name\":\"Savings\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.nature").value("ASSET"))
                .andExpect(jsonPath("$.system").value(false)).andReturn().getResponse().getContentAsString();
        String group = JsonPath.read(made, "$.id");
        send(post(BASE + "/ledger-groups"), a, "{\"parentId\":\"" + banks + "\",\"name\":\"savings\"}")
                .andExpect(status().isConflict());
        send(post(BASE + "/ledgers"), a, "{\"name\":\"Town bank\",\"kind\":\"EXPENSE\",\"groupId\":\"" + group + "\"}")
                .andExpect(status().isBadRequest());
        String added = send(post(BASE + "/ledgers"), a, "{\"name\":\"Town bank\",\"kind\":\"ASSET\",\"groupId\":\"" + group + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String ledger = JsonPath.read(added, "$.id");

        send(put(BASE + "/ledgers/" + ledger + "/opening"), a, "{\"amount\":\"10.555\",\"side\":\"DR\"}")
                .andExpect(status().isBadRequest());
        send(put(BASE + "/ledgers/" + ledger + "/opening"), a, "{\"amount\":\"10\"}").andExpect(status().isBadRequest());
        send(put(BASE + "/ledgers/" + ledger + "/opening"), a, "{\"amount\":\"2500.50\",\"side\":\"DR\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.openingAmount").value("2500.50"))
                .andExpect(jsonPath("$.openingSide").value("DR"));
        send(put(BASE + "/ledgers/" + ledger + "/opening"), a, "{\"amount\":\"0\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.openingAmount").value("0.00"));

        // Another business can use none of it.
        send(put(BASE + "/ledgers/" + ledger + "/opening"), b, "{\"amount\":\"1\",\"side\":\"DR\"}")
                .andExpect(status().isNotFound());
        send(post(BASE + "/ledger-groups"), b, "{\"parentId\":\"" + banks + "\",\"name\":\"Theirs\"}")
                .andExpect(status().isNotFound());
        send(post(BASE + "/ledgers"), b, "{\"name\":\"Theirs\",\"kind\":\"ASSET\",\"groupId\":\"" + group + "\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void anOwnGroupMovesWithinItsKindAndIsDeletedOnlyWhenEmpty() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "chartmva", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "chartmvb", "items-terms");
        String chart = call(get(BASE + "/chart"), a).andReturn().getResponse().getContentAsString();
        call(get(BASE + "/chart"), b);
        String banks = JsonPath.<java.util.List<String>>read(chart, "$.groups[?(@.name == 'Bank Accounts')].id").getFirst();
        String cash = JsonPath.<java.util.List<String>>read(chart, "$.groups[?(@.name == 'Cash-in-hand')].id").getFirst();
        String sales = JsonPath.<java.util.List<String>>read(chart, "$.groups[?(@.name == 'Sales Accounts')].id").getFirst();
        String outer = group(a, banks, "Outer");
        String inner = group(a, outer, "Inner");
        String groups = BASE + "/ledger-groups/";

        send(put(groups + outer + "/parent"), a, "{\"parentId\":\"" + inner + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_GROUP_LOOP"));
        send(put(groups + outer + "/parent"), a, "{\"parentId\":\"" + sales + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_GROUP_NATURE_DIFFERS"));
        send(put(groups + banks + "/parent"), a, "{\"parentId\":\"" + cash + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_GROUP_IS_SYSTEM"));
        send(put(groups + outer + "/parent"), b, "{\"parentId\":\"" + cash + "\"}").andExpect(status().isNotFound());
        send(put(groups + outer + "/parent"), a, "{\"parentId\":\"" + cash + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.parentId").value(cash));

        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(groups + outer), a).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_GROUP_NOT_EMPTY"));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(groups + banks), a).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNTING_GROUP_IS_SYSTEM"));
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(groups + inner), b).andExpect(status().isNotFound());
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(groups + inner), a).andExpect(status().isNoContent());
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(groups + outer), a).andExpect(status().isNoContent());
        assertThat(count(a, "select count(*) from ledger_group where name in ('Outer', 'Inner')")).isZero();
        assertThat(count(a, "select count(*) from audit_log where summary = 'Moved ledger group Outer'")).isEqualTo(1);
    }

    private String group(SignedUp who, String parent, String name) throws Exception {
        return JsonPath.read(send(post(BASE + "/ledger-groups"), who, "{\"parentId\":\"" + parent + "\",\"name\":\"" + name + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void party(SignedUp who, String type, String name) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(
                "insert into party (id, tenant_id, party_type, name, created_at, updated_at) values (?, ?, ?, ?, now(), now())",
                java.util.UUID.randomUUID(), who.tenantId(), type, name));
    }

    private ResultActions send(MockHttpServletRequestBuilder req, SignedUp who, String json) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions rename(String path, SignedUp who, String name) throws Exception {
        return mvc.perform(put(BASE + path).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\"}"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private int count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Integer.class));
    }
}
