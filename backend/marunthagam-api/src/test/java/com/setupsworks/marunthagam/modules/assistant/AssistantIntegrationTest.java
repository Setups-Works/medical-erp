package com.setupsworks.marunthagam.modules.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
 * The assistant end to end with a scripted model (never a real provider): the switch and notice, redaction on what leaves, tools by
 * permission, figures from services only, refusals, quota, replay, another business (critical scenario #16), row security failing
 * closed and no leak through a small connection pool. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=ai-terms",
        "meno.rate-limit.enabled=false",
        "meno.assistant.tenant-per-minute=1000",
        "spring.datasource.hikari.maximum-pool-size=5",
        "meno.compliance.vault.wrapping-keyring=test:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "meno.compliance.vault.key-id=test"
})
@AutoConfigureMockMvc
class AssistantIntegrationTest {

    private static final String A = "/api/v1/assistant";
    private static final String S = "/api/v1/admin/assistant/settings";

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

    private record Shop(UUID branch, UUID fy, UUID item, UUID early, UUID late) {
    }

    /** Every message list the model was given. */
    private final List<List<LlmClient.Message>> sent = new CopyOnWriteArrayList<>();

    private volatile Script script;

    private interface Script {

        LlmClient.Reply reply(List<LlmClient.Message> messages);
    }

    private static LlmClient.Reply call(String tool, String arguments) {
        return new LlmClient.Reply("", List.of(new LlmClient.ToolCall("c-" + UUID.randomUUID(), tool, arguments)), 10, 3);
    }

    private static LlmClient.Reply say(String text) {
        return new LlmClient.Reply(text, List.of(), 20, 7);
    }

    /** One tool round, then the words. */
    private static Script once(String tool, String arguments, String words) {
        return m -> m.getLast().role().equals("tool") ? say(words) : call(tool, arguments);
    }

    @BeforeEach
    void scriptTheModel() {
        sent.clear();
        when(llm.available()).thenReturn(true);
        when(llm.model()).thenReturn("scripted");
        org.mockito.Mockito.doAnswer(i -> {
            List<LlmClient.Message> messages = i.getArgument(0);
            sent.add(messages);
            return script.reply(messages);
        }).when(llm).chat(any(), any());
    }

    private ResultActions put(String bearer, String url, String body, String ifMatch) throws Exception {
        var req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private void switchOn(SignedUp who) throws Exception {
        put(who.bearer(), S, "{\"enabled\":true,\"acceptNoticeVersion\":\"2026-12\",\"sendPartyNames\":false}", null).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
    }

    private ResultActions ask(String bearer, UUID conversation, String text, String key) throws Exception {
        return send(bearer, A + "/conversations/" + conversation + "/messages", "{\"text\":\"" + text + "\"}", UUID.fromString(key));
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private String everythingSent() {
        return sent.stream().flatMap(List::stream).map(m -> String.valueOf(m.content()) + m.toolCalls()).reduce("", String::concat);
    }

    @Test
    void theOwnerSwitchesItOnAfterTheNoticeAndTheAnswerComesFromTheShopsOwnFigures() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "aia-a", "ai-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "aia-b", "ai-terms");
        Shop shop = shop(owner);
        String b = owner.bearer();
        String body = "{\"customerName\":\"Lakshmi Devi\",\"lines\":[" + line(shop.early(), shop, "\"qty\":\"2\"") + "],\"payments\":[{\"tender\":\"CASH\",\"amount\":\"224\"}]}";
        send(b, "/api/v1/pos/bills", body, UUID.randomUUID()).andExpect(status().isCreated());
        UUID chat = Uuids.v7();

        // Off until the notice is accepted.
        script = once("get_sales_summary", "{}", "Sales came to 224.00.");
        ask(b, chat, "How are sales?", key()).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ASSISTANT_DISABLED"));
        get(b, S).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.noticeAccepted").value(false)).andExpect(jsonPath("$.noticeVersion").value("2026-12")).andExpect(jsonPath("$.notice").isNotEmpty());
        put(b, S, "{\"enabled\":true,\"sendPartyNames\":false}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("acceptNoticeVersion"));
        put(b, S, "{\"enabled\":true,\"acceptNoticeVersion\":\"1999\",\"sendPartyNames\":false}", null).andExpect(status().isConflict());
        put(b, S, "{\"enabled\":true,\"acceptNoticeVersion\":\"2026-12\",\"sendPartyNames\":false,\"dailyQuota\":100000}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("dailyQuota"));
        switchOn(owner);
        put(b, S, "{\"enabled\":true,\"sendPartyNames\":false}", null).andExpect(status().isConflict());

        // The figure the model states is the service's; names, phone numbers and e-mail never leave.
        String answer = ask(b, chat, "Lakshmi Devi phone 9876543210 mail l@example.com: how were sales today?", key()).andExpect(status().isOk())
                .andExpect(jsonPath("$.message.text").value("Sales came to 224.00.")).andExpect(jsonPath("$.message.toolsUsed[0]").value("get_sales_summary"))
                .andExpect(jsonPath("$.message.cards[0].rows[-1][4]").value("224.00")).andReturn().getResponse().getContentAsString();
        assertThat(everythingSent()).doesNotContain("Lakshmi", "9876543210", "example.com").contains("[name]", "[phone]", "[email]");
        assertThat((String) TenantContext.callAsSystem(() -> jdbc.queryForObject("select string_agg(body, ' ') from ai_message where tenant_id = ?", String.class, owner.tenantId()))).doesNotContain("Lakshmi", "9876543210");

        // A figure the services didn't give is not shown.
        script = once("get_sales_summary", "{}", "Sales came to 999999.");
        ask(b, chat, "And now?", key()).andExpect(jsonPath("$.message.text").value("Here are the figures from your records."));
        // A quote is priced by Marunthagam exactly as the counter would: two strips at MRP 112.
        script = once("quote_bill", "{\"lines\":[{\"itemId\":\"" + shop.item() + "\",\"qty\":2}]}", "Two strips come to 224.00.");
        ask(b, chat, "What would 2 strips cost?", key()).andExpect(jsonPath("$.message.cards[0].rows[-1][4]").value("224.00")).andExpect(jsonPath("$.message.text").value("Two strips come to 224.00."));
        // Bad arguments are not run; the model is told once.
        script = m -> m.getLast().role().equals("tool") ? say("I could not read that period.") : call("get_sales_summary", "{\"from\":\"2001-01-01\"}");
        ask(b, chat, "Sales since 2001?", key()).andExpect(jsonPath("$.message.cards.length()").value(0)).andExpect(jsonPath("$.message.toolsUsed.length()").value(0));
        // Asked to change something: refused without calling the model.
        int calls = sent.size();
        ask(b, chat, "Cancel bill 1", key()).andExpect(status().isOk()).andExpect(jsonPath("$.link").value("/dashboard/"));
        assertThat(sent).hasSize(calls);

        // A retry returns the same answer without asking again.
        script = once("get_payment_mode_split", "{}", "All of it was cash.");
        String k = key();
        String first = ask(b, chat, "How was it paid?", k).andReturn().getResponse().getContentAsString();
        calls = sent.size();
        ask(b, chat, "How was it paid?", k).andExpect(jsonPath("$.message.id").value((String) JsonPath.read(first, "$.message.id")));
        assertThat(sent).hasSize(calls);

        // Listing, rating, usage and the log without any text.
        get(b, A).andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.conversations.length()").value(1)).andExpect(jsonPath("$.suggestions.length()").value(6));
        get(b, A + "/conversations/" + chat).andExpect(status().isOk()).andExpect(jsonPath("$.messages.length()").value(12));
        String messageId = JsonPath.read(answer, "$.message.id");
        put(b, A + "/messages/" + messageId + "/rating", "{\"rating\":1}", null).andExpect(status().isNoContent());
        put(b, A + "/messages/" + messageId + "/rating", "{\"rating\":5}", null).andExpect(status().isUnprocessableEntity());
        get(b, S).andExpect(jsonPath("$.usage.questionsToday").value(6)).andExpect(jsonPath("$.usage.tokensIn").value(org.hamcrest.Matchers.greaterThan(0))).andExpect(jsonPath("$.usage.byUser.length()").value(1));
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from information_schema.columns where table_name = 'ai_question_log' and column_name in ('body', 'question', 'prompt', 'answer')", Long.class))).isZero();
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'ASSISTANT_SETTING'", Long.class, owner.tenantId()))).isEqualTo(1L);

        // Critical scenario #16: another business, even handed this one's ids, gets nothing of it.
        switchOn(other);
        get(other.bearer(), A + "/conversations/" + chat).andExpect(status().isNotFound());
        put(other.bearer(), A + "/messages/" + messageId + "/rating", "{\"rating\":1}", null).andExpect(status().isNotFound());
        script = once("quote_bill", "{\"lines\":[{\"itemId\":\"" + shop.item() + "\",\"qty\":1}]}", "No such item.");
        ask(other.bearer(), chat, "Price it", key()).andExpect(status().isNotFound());
        ask(other.bearer(), Uuids.v7(), "Price " + shop.item(), key()).andExpect(jsonPath("$.message.cards.length()").value(0));
        assertThat(everythingSent().substring(everythingSent().lastIndexOf("Price"))).doesNotContain("Feverfix");

        // Row security fails closed: with no business set, nothing is visible.
        assertThat((Long) jdbc.queryForObject("select count(*) from ai_question_log", Long.class)).isZero();
        assertThat((Long) jdbc.queryForObject("select count(*) from ai_message", Long.class)).isZero();
        assertThat((Long) TenantContext.callAs(other.tenantId(), other.userId(), () -> jdbc.queryForObject("select count(*) from ai_message where tenant_id = ?", Long.class, owner.tenantId()))).isZero();
    }

    @Test
    void toolsFollowPermissionsAndTheQuotaAndProviderFailuresAreHandled() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "aia-c", "ai-terms");
        Shop shop = shop(owner);
        switchOn(owner);
        String accountant = staff(owner, "ACCOUNTANT");
        String billing = staff(owner, "BILLING_OPERATOR");
        get(billing, A).andExpect(status().isForbidden());
        get(accountant, S).andExpect(status().isForbidden());
        put(accountant, S, "{\"enabled\":false,\"sendPartyNames\":true}", null).andExpect(status().isForbidden());

        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) select id, tenant_id, ?, now() from app_user where tenant_id = ? and id <> ? on conflict do nothing", shop.branch(), owner.tenantId(), owner.userId()));
        // A tool the person may not use is neither offered nor run when forced.
        List<String> offered = new ArrayList<>();
        org.mockito.Mockito.doAnswer(i -> {
            List<LlmClient.Message> m = i.getArgument(0);
            List<LlmClient.Tool> tools = i.getArgument(1);
            sent.add(m);
            tools.forEach(t -> offered.add(t.name()));
            return m.getLast().role().equals("tool") ? say("I can't see stock for you.") : call("quote_bill", "{}");
        }).when(llm).chat(any(), any());
        ask(accountant, Uuids.v7(), "Price a strip please", key()).andExpect(status().isOk()).andExpect(jsonPath("$.message.cards.length()").value(0));
        assertThat(offered).contains("get_sales_summary").doesNotContain("quote_bill");
        assertThat(everythingSent()).contains("not available to this person");

        // The provider down: a friendly 503, nothing counted, the same key works later.
        org.mockito.Mockito.doThrow(new LlmClient.LlmUnavailableException("down")).when(llm).chat(any(), any());
        String k = key();
        UUID chat = Uuids.v7();
        ask(owner.bearer(), chat, "How are sales?", k).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ASSISTANT_PROVIDER_UNAVAILABLE"));
        String settings = get(owner.bearer(), S).andReturn().getResponse().getContentAsString();
        int version = JsonPath.read(settings, "$.version");
        put(owner.bearer(), S, "{\"enabled\":true,\"sendPartyNames\":false,\"dailyQuota\":1}", "\"" + version + "\"").andExpect(status().isOk()).andExpect(jsonPath("$.effectiveQuota").value(1));
        scriptTheModel();
        script = m -> say("Ask me about sales.");
        ask(owner.bearer(), chat, "How are sales?", k).andExpect(status().isOk());
        ask(owner.bearer(), chat, "Again?", key()).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("ASSISTANT_QUOTA_EXCEEDED"));
        ask(owner.bearer(), chat, " ", key()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ASSISTANT_MESSAGE_INVALID"));
        send(owner.bearer(), A + "/conversations/" + chat + "/messages", "{\"text\":\"hi\",\"branchId\":\"" + UUID.randomUUID() + "\"}", UUID.randomUUID()).andExpect(status().isForbidden());
    }

    @Test
    void manyQuestionsFromTwoBusinessesThroughAPoolOfFiveNeverCross() throws Exception {
        SignedUp one = CrossTenantSupport.signUp(mvc, "aia-d", "ai-terms");
        SignedUp two = CrossTenantSupport.signUp(mvc, "aia-e", "ai-terms");
        Shop first = shop(one);
        shop(two);
        TenantContext.callAs(two.tenantId(), two.userId(), () -> jdbc.update("update item set name = 'Otherfix 250' where tenant_id = ?", two.tenantId()));
        switchOn(one);
        switchOn(two);
        script = once("search_inventory", "{\"query\":\"fix\"}", "Here it is.");
        var pool = Executors.newFixedThreadPool(8);
        AtomicInteger checked = new AtomicInteger();
        try {
            List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                SignedUp who = i % 2 == 0 ? one : two;
                String mine = i % 2 == 0 ? "Feverfix" : "Otherfix";
                String theirs = i % 2 == 0 ? "Otherfix" : "Feverfix";
                jobs.add(pool.submit(() -> {
                    String body = ask(who.bearer(), Uuids.v7(), "Do we have fix?", key()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    assertThat(body).contains(mine).doesNotContain(theirs);
                    checked.incrementAndGet();
                    return null;
                }));
            }
            for (var job : jobs) {
                job.get();
            }
        } finally {
            pool.shutdown();
        }
        assertThat(checked.get()).isEqualTo(40);
        assertThat(first).isNotNull();
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions get(String bearer, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                .header("Authorization", bearer));
    }

    private ResultActions send(String bearer, String url, String body, UUID key) throws Exception {
        var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body).header("Authorization", bearer);
        if (key != null) {
            req.header("Idempotency-Key", key.toString());
        }
        return mvc.perform(req);
    }

    private static String line(UUID batch, Shop shop, String rest) {
        return "{\"itemId\":\"" + shop.item() + "\",\"batchId\":\"" + batch + "\"," + rest + "}";
    }

    /** A shop with a number series, a medicine with a rate, and two batches of 10 strips at MRP 112. */
    private Shop shop(SignedUp who) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate start = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Shop shop = new Shop(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        UUID company = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    shop.branch(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, now(), now())""", shop.fy(), who.tenantId(), company, start,
                    start.plusYears(1).minusDays(1), start);
            UUID maker = Uuids.v7();
            jdbc.update("""
                    insert into manufacturer (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Acme Labs', true, now(), now())""", maker, who.tenantId());
            jdbc.update("""
                    insert into item (id, tenant_id, name, composition, manufacturer_id, hsn_code, pack_type,
                                      pack_quantity, pack_label, is_active, created_at, updated_at)
                    values (?, ?, 'Feverfix 500', 'Paracetamol 500 mg', ?, '30049099', 'STRIP', 10, 'Strip of 10',
                            true, now(), now())""", shop.item(), who.tenantId(), maker);
            jdbc.update("""
                    insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                    values (?, ?, ?, '8901234567890', 'EAN13', now(), now())""", Uuids.v7(), who.tenantId(),
                    shop.item());
            for (Object[] b : new Object[][] { { shop.early(), "EARLY", today.plusDays(200) },
                    { shop.late(), "LATE", today.plusDays(500) } }) {
                jdbc.update("""
                        insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, status,
                                           created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, 112, 'ACTIVE', now(), now())""", b[0], who.tenantId(),
                        shop.branch(), shop.item(), b[1], b[2]);
                jdbc.update("""
                        insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at)
                        values (?, ?, ?, 10, now(), now())""", b[0], who.tenantId(), shop.branch());
            }
            return null;
        });
        String from = start.toString();
        String rate = JsonPath.read(send(who.bearer(), "/api/v1/tax-rates",
                "{\"rate\":\"12.00\",\"validFrom\":\"" + from + "\"}", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(who.bearer(), "/api/v1/hsn-rates",
                "{\"hsn\":\"30049099\",\"taxRateId\":\"" + rate + "\",\"validFrom\":\"" + from + "\"}", null)
                .andExpect(status().isCreated());
        send(who.bearer(), "/api/v1/number-series", "{\"branchId\":\"" + shop.branch() + "\",\"docType\":\"INV\","
                + "\"fyId\":\"" + shop.fy() + "\",\"prefix\":\"INV\",\"padding\":6}", null)
                .andExpect(status().isCreated());
        return shop;
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
