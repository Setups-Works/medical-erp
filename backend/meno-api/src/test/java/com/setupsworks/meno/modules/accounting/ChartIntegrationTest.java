package com.setupsworks.meno.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.meno.modules.notification.api.EmailSender;
import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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
 * The default chart of accounts (ACX-11, ACX-15) on PostgreSQL 17: 24 groups and 43 ledgers, once; renamable, never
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
                .andExpect(jsonPath("$.groups.length()").value(24)).andExpect(jsonPath("$.ledgers.length()").value(43))
                .andExpect(jsonPath("$.ledgers[?(@.system == false)]").isEmpty())
                .andReturn().getResponse().getContentAsString();
        // Reading it again writes nothing.
        call(get(BASE + "/chart"), a).andExpect(jsonPath("$.ledgers.length()").value(43));
        assertThat(count(a, "select count(*) from ledger_account")).isEqualTo(43);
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
