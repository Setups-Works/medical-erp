package com.setupsworks.marunthagam.modules.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.integrations.api.LlmClient;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * MKT-09 with a scripted model (never a real provider): off until the owner switches it on, what leaves is redacted, what the model
 * says is not trusted, nothing is saved in the medicine master, the shared quota, permissions and another business.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=ai-terms",
        "meno.rate-limit.enabled=false",
        "meno.assistant.tenant-per-minute=1000",
        "meno.assistant.items.lines-per-question=3"
})
@AutoConfigureMockMvc
class ItemProposalIntegrationTest {

    private static final String P = "/api/v1/assistant/item-proposals";
    private static final String S = "/api/v1/admin/assistant/settings";
    private static final String LINE = "{\"row\":2,\"cells\":[\"DOLO 650 TAB\",\"15\",\"30049099\",\"B12\",\"04/28\",\"Call 9876543210\"]}";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @MockitoBean
    EmailSender emailSender;
    @MockitoBean
    LlmClient llm;

    private final List<LlmClient.Message> sent = new CopyOnWriteArrayList<>();
    private volatile LlmClient.Reply reply;

    private static LlmClient.Reply medicines(String json) {
        return new LlmClient.Reply("", List.of(new LlmClient.ToolCall("c1", "propose_medicines", "{\"medicines\":" + json + "}")), 50, 20);
    }

    @BeforeEach
    void scriptTheModel() {
        sent.clear();
        when(llm.available()).thenReturn(true);
        when(llm.model()).thenReturn("scripted");
        org.mockito.Mockito.doAnswer(i -> {
            sent.addAll(i.getArgument(0));
            if (reply == null) {
                throw new LlmClient.LlmUnavailableException("timeout");
            }
            return reply;
        }).when(llm).chat(any(), any());
    }

    private ResultActions propose(String bearer, String lines) throws Exception {
        return mvc.perform(post(P).contentType(MediaType.APPLICATION_JSON).content("{\"headings\":[\"Item\",\"Pack\",\"HSN\",\"Batch\",\"Exp\",\"Note\"],\"lines\":[" + lines + "]}").header("Authorization", bearer));
    }

    private ResultActions write(String bearer, String url, String body) throws Exception {
        return mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer));
    }

    private void switchOn(SignedUp who, int quota) throws Exception {
        write(who.bearer(), S, "{\"enabled\":true,\"acceptNoticeVersion\":\"2026-12\",\"sendPartyNames\":false,\"dailyQuota\":" + quota + "}").andExpect(status().isOk());
        write(who.bearer(), P + "/setting", "{\"enabled\":true}").andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
    }

    private long count(SignedUp who, String table) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?", Long.class, who.tenantId()));
    }

    @Test
    void theModelOnlyProposesAndWhatItMakesUpIsMarkedOrLeftOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "aii-a", "ai-terms");
        String b = owner.bearer();
        reply = medicines("""
                [{"line":2,"name":"Dolo 650 Tablet","brand":"Dolo 650","composition":"Paracetamol 650 mg","manufacturer":"Micro Labs","dosageForm":"Tablet",
                  "packQuantity":"15","hsnCode":"30049099","schedule":"H1","mrp":"1.00"},
                 {"line":2,"name":"Dolo again"},{"line":9,"name":"Dolo not sent"}]""");

        // Off until the assistant and then this switch are turned on.
        mvc.perform(get(P).header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.assistantOn").value(false)).andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.mayEnable").value(true)).andExpect(jsonPath("$.explanation").isNotEmpty()).andExpect(jsonPath("$.linesPerQuestion").value(3));
        propose(b, LINE).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ASSISTANT_ITEMS_OFF"));
        write(b, P + "/setting", "{\"enabled\":true}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ASSISTANT_DISABLED"));
        write(b, P + "/setting", "{}").andExpect(status().isBadRequest());
        write(b, S, "{\"enabled\":true,\"acceptNoticeVersion\":\"2026-12\",\"sendPartyNames\":false}").andExpect(status().isOk());
        propose(b, LINE).andExpect(status().isForbidden());
        assertThat(sent).isEmpty();
        write(b, P + "/setting", "{\"enabled\":true}").andExpect(status().isOk());

        long items = count(owner, "item");
        String body = propose(b, LINE).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].row").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Dolo 650 Tablet")).andExpect(jsonPath("$.items[0].packQuantity").value("15"))
                .andExpect(jsonPath("$.items[0].hsnCode").value("30049099")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.items[0].guessed")).contains("composition", "manufacturer").doesNotContain("brand", "hsnCode", "packQuantity");
        assertThat(body).doesNotContain("H1", "mrp");
        assertThat(sent.toString()).contains("DOLO 650 TAB", "[phone]").doesNotContain("9876543210");
        assertThat(count(owner, "item")).isEqualTo(items);
        assertThat((String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select kind || ' ' || outcome || ' ' || tokens_in from ai_question_log where tenant_id = ?", String.class, owner.tenantId())))
                .isEqualTo("ITEMS ANSWERED 50");

        // An HSN or a pack size that is not on the line, and a name that has nothing to do with it, are not passed on.
        reply = medicines("[{\"line\":2,\"name\":\"Dolo 650\",\"packQuantity\":\"10\",\"hsnCode\":\"3003\"}]");
        propose(b, LINE).andExpect(jsonPath("$.items[0].name").value("Dolo 650")).andExpect(jsonPath("$.items[0].packQuantity").doesNotExist()).andExpect(jsonPath("$.items[0].hsnCode").doesNotExist());
        reply = medicines("[{\"line\":2,\"name\":\"Crocin\"}]");
        propose(b, LINE).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        reply = new LlmClient.Reply("Here you go", List.of(new LlmClient.ToolCall("c", "delete_items", "{}"), new LlmClient.ToolCall("d", "propose_medicines", "not json")), 1, 1);
        propose(b, LINE).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));

        write(b, P + "/setting", "{\"enabled\":false}").andExpect(jsonPath("$.enabled").value(false));
        propose(b, LINE).andExpect(status().isForbidden());
    }

    @Test
    void badLinesAMissingKeyAFailingProviderAndTheQuotaAreExplained() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "aii-c", "ai-terms");
        String b = owner.bearer();
        switchOn(owner, 2);
        reply = medicines("[{\"line\":2,\"name\":\"Dolo 650\"}]");
        propose(b, "").andExpect(status().isBadRequest());
        propose(b, "{\"row\":0,\"cells\":[\"x\"]}").andExpect(status().isBadRequest());
        propose(b, LINE + "," + LINE).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ASSISTANT_ITEMS_INVALID"));
        propose(b, "{\"row\":2,\"cells\":[\" \"]}").andExpect(status().isUnprocessableEntity());
        propose(b, "{\"row\":2,\"cells\":[\"" + "x".repeat(201) + "\"]}").andExpect(status().isUnprocessableEntity());
        propose(b, IntStream.range(1, 5).mapToObj(i -> "{\"row\":" + i + ",\"cells\":[\"Dolo\"]}").collect(Collectors.joining(","))).andExpect(status().isUnprocessableEntity());
        assertThat(sent).isEmpty();

        when(llm.available()).thenReturn(false);
        mvc.perform(get(P).header("Authorization", b)).andExpect(jsonPath("$.providerReady").value(false)).andExpect(jsonPath("$.questionsLeft").value(2));
        propose(b, LINE).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ASSISTANT_PROVIDER_UNAVAILABLE"));
        when(llm.available()).thenReturn(true);

        // A failed question is not counted.
        LlmClient.Reply good = reply;
        reply = null;
        propose(b, LINE).andExpect(status().isServiceUnavailable());
        reply = good;
        propose(b, LINE).andExpect(status().isOk()).andExpect(jsonPath("$.questionsLeft").value(1));
        propose(b, LINE).andExpect(status().isOk()).andExpect(jsonPath("$.questionsLeft").value(0));
        propose(b, LINE).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("ASSISTANT_QUOTA_EXCEEDED"));
    }

    @Test
    void anotherBusinessAndPeopleWithoutThePermissionAreKeptOut() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "aii-d", "ai-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "aii-e", "ai-terms");
        switchOn(owner, 5);
        reply = medicines("[{\"line\":2,\"name\":\"Dolo 650\"}]");
        propose(owner.bearer(), LINE).andExpect(status().isOk());

        // One business's switch, quota and log are its own.
        mvc.perform(get(P).header("Authorization", other.bearer())).andExpect(jsonPath("$.enabled").value(false));
        propose(other.bearer(), LINE).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ASSISTANT_ITEMS_OFF"));
        assertThat((Long) TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.queryForObject("select count(*) from ai_question_log", Long.class))).isZero();
        assertThat(count(owner, "ai_question_log")).isEqualTo(1);

        String biller = member(owner, "BILLING_OPERATOR");
        mvc.perform(get(P).header("Authorization", biller)).andExpect(status().isForbidden());
        propose(biller, LINE).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        String stock = member(owner, "INVENTORY_MANAGER");
        propose(stock, LINE).andExpect(status().isOk());
        write(stock, P + "/setting", "{\"enabled\":false}").andExpect(status().isForbidden());
        mvc.perform(get(P)).andExpect(status().isUnauthorized());
    }

    private String member(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
