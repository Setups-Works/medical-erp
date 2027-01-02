package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Notice;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier.Severity;
import com.setupsworks.marunthagam.modules.notification.api.PushSender;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Push;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Receipt;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.Result;
import com.setupsworks.marunthagam.modules.notification.api.PushSender.State;
import com.setupsworks.marunthagam.modules.notification.service.PushService;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** MF-07 on PostgreSQL 17, with a made-up push provider: who gets a push, what it says, and when a phone stops getting any. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=push-terms"
})
@AutoConfigureMockMvc
class PushPhoneIntegrationTest {

    private static final String URL = "/api/v1/push-phone";
    private static final int WAIT = 5000;
    /** Long enough for a push that must not come. */
    private static final int QUIET = 700;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    InAppNotifier notifier;

    @Autowired
    PushService push;

    @Autowired
    TransactionTemplate tx;

    @MockitoBean
    PushSender sender;

    record Session(String access, String refresh) {

        String bearer() {
            return "Bearer " + access;
        }
    }

    @BeforeEach
    void accepts() {
        when(sender.enabled()).thenReturn(true);
        answer(new Result(State.ACCEPTED, "ticket-1"));
    }

    private void answer(Result result) {
        doAnswer(call -> call.<List<Push>>getArgument(0).stream().map(p -> result).toList()).when(sender).send(any());
    }

    private static String token() {
        return "ExponentPushToken[" + UUID.randomUUID().toString().replace("-", "") + "]";
    }

    private Session signIn(SignedUp who) throws Exception {
        String json = mvc.perform(post("/api/v1/auth/app/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"tenant-pass-123\"}".formatted(who.email()))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Session(JsonPath.read(json, "$.accessToken"), JsonPath.read(json, "$.refreshToken"));
    }

    private void register(Session session, String token) throws Exception {
        mvc.perform(put(URL).header("Authorization", session.bearer()).contentType(MediaType.APPLICATION_JSON).content(body(token, "IOS")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registered").value(true)).andExpect(jsonPath("$.available").value(true));
    }

    private static String body(String token, String platform) {
        return "{\"token\":\"%s\",\"platform\":\"%s\"}".formatted(token, platform);
    }

    private void isRegistered(Session session, boolean yes) throws Exception {
        mvc.perform(get(URL).header("Authorization", session.bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.registered").value(yes));
    }

    private void approval(SignedUp who) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> notifier.notify(who.userId(), new Notice("APPROVAL_REQUEST", Severity.WARNING,
                "Approval needed: 18% discount for Kumar, Rs 4,250", null, "/admin/approvals/?type=discount")));
    }

    private List<Push> sent() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Push>> pushes = ArgumentCaptor.forClass(List.class);
        verify(sender, timeout(WAIT)).send(pushes.capture());
        return pushes.getValue();
    }

    private int rows(String token) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from push_phone where token = ?", Integer.class, token));
    }

    private void goesAway(String token) throws InterruptedException {
        for (int i = 0; i < 50 && rows(token) > 0; i++) {
            Thread.sleep(100);
        }
        assertThat(rows(token)).isZero();
    }

    @Test
    void anApprovalIsPushedWithoutSayingWhoOrHowMuch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushone", "push-terms");
        Session phone = signIn(owner);
        String token = token();
        isRegistered(phone, false);
        register(phone, token);
        register(phone, token); // each start of the app
        isRegistered(phone, true);

        approval(owner);
        assertThat(sent()).containsExactly(new Push(token, "An approval is waiting", "APPROVAL_REQUEST", "/admin/approvals/?type=discount"));
    }

    @Test
    void anotherBusinessNeitherSeesNorRemovesNorGetsIt() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pusha", "push-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pushb", "push-terms");
        Session phoneA = signIn(a);
        Session phoneB = signIn(b);
        String tokenA = token();
        String tokenB = token();
        register(phoneA, tokenA);
        isRegistered(phoneB, false);
        mvc.perform(delete(URL).header("Authorization", phoneB.bearer())).andExpect(status().isNoContent());
        isRegistered(phoneA, true);

        register(phoneB, tokenB);
        assertThat(TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.queryForList("select token from push_phone", String.class))).containsExactly(tokenB);
        approval(b);
        assertThat(sent()).extracting(Push::token).containsExactly(tokenB);
    }

    @Test
    void aPhoneThatChangesHandsLeavesThePersonBefore() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pushold", "push-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pushnew", "push-terms");
        Session before = signIn(a);
        Session now = signIn(b);
        String token = token();
        register(before, token);
        register(now, token);
        isRegistered(before, false);
        isRegistered(now, true);
        approval(a);
        verify(sender, after(QUIET).never()).send(any());
    }

    @Test
    void signingOutEndsIt() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushout", "push-terms");
        Session phone = signIn(owner);
        Session other = signIn(owner);
        String token = token();
        String otherToken = token();
        register(phone, token);
        register(other, otherToken);
        mvc.perform(post("/api/v1/auth/app/logout").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + phone.refresh() + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(rows(token)).isZero();
        assertThat(rows(otherToken)).isEqualTo(1);
        // The access token still works for some minutes; the phone must not come back with it.
        mvc.perform(put(URL).header("Authorization", phone.bearer()).contentType(MediaType.APPLICATION_JSON).content(body(token, "IOS"))).andExpect(status().isUnauthorized());
        assertThat(rows(token)).isZero();

        // Signed out everywhere: nothing is sent, and the phone is forgotten.
        mvc.perform(post("/api/v1/auth/logout-all").header("Authorization", other.bearer())).andExpect(status().isNoContent());
        approval(owner);
        goesAway(otherToken);
        verify(sender, never()).send(any());
    }

    @Test
    void aMutedAlertAndARolledBackOneAreNotPushed() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushmute", "push-terms");
        Session phone = signIn(owner);
        register(phone, token());
        mvc.perform(put("/api/v1/notification-choices/mine/LOW_STOCK").header("Authorization", phone.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isOk());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> notifier.notify(owner.userId(), new Notice("LOW_STOCK", Severity.WARNING, "Low", null, null)));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> tx.execute(s -> {
            approval(owner);
            s.setRollbackOnly();
            return null;
        }));
        verify(sender, after(QUIET).never()).send(any());
    }

    @Test
    void manyNoticesOfOneKindArePushedOnce() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushmany", "push-terms");
        register(signIn(owner), token());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> tx.execute(s -> {
            IntStream.range(0, 40).forEach(i -> notifier.notify(owner.userId(), new Notice("LOW_STOCK", Severity.WARNING, "Low stock: item " + i, null, "/inventory/low-stock")));
            notifier.notify(owner.userId(), new Notice("SOMETHING_NEW", Severity.INFO, "Secret words", "More of them", null));
            return null;
        }));
        assertThat(sent()).extracting(Push::title).containsExactly("Stock is running low", "You have a new alert");
    }

    @Test
    void aPhoneTheProviderNoLongerKnowsIsRemoved() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushgone", "push-terms");
        Session phone = signIn(owner);
        String token = token();
        register(phone, token);
        answer(new Result(State.FAILED, null));
        approval(owner);
        sent();
        assertThat(rows(token)).isEqualTo(1);
        answer(new Result(State.GONE, null));
        approval(owner);
        goesAway(token);
    }

    @Test
    void aReceiptThatSaysGoneRemovesThePhoneLater() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushrcpt", "push-terms");
        String token = token();
        String kept = token();
        register(signIn(owner), token);
        register(signIn(owner), kept);
        doAnswer(call -> call.<List<Push>>getArgument(0).stream().map(p -> new Result(State.ACCEPTED, "t-" + p.token())).toList()).when(sender).send(any());
        when(sender.receipts(anyCollection())).thenReturn(Map.of("t-" + token, Receipt.GONE, "t-" + kept, Receipt.DELIVERED));
        approval(owner);
        sent();
        for (int i = 0; i < 50 && tickets(token, kept) < 2; i++) {
            Thread.sleep(100);
        }
        // Too early to ask.
        ReflectionTestUtils.invokeMethod(push, "readReceipts");
        assertThat(rows(token)).isEqualTo(1);
        TenantContext.callAsSystem(() -> jdbc.update("update push_phone set ticket_at = ticket_at - interval '20 minutes' where token in (?, ?)", token, kept));
        ReflectionTestUtils.invokeMethod(push, "readReceipts");
        assertThat(rows(token)).isZero();
        assertThat(rows(kept)).isEqualTo(1);
        assertThat(tickets(token, kept)).isZero();
    }

    private int tickets(String a, String b) {
        return TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from push_phone where token in (?, ?) and ticket_id is not null", Integer.class, a, b));
    }

    @Test
    void checksWhatItIsSentAndWhoAsks() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "pushbad", "push-terms");
        Session phone = signIn(owner);
        for (String bad : List.of(body("not-a-token", "IOS"), body(token(), "WINDOWS"), "{}")) {
            mvc.perform(put(URL).header("Authorization", phone.bearer()).contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        when(sender.enabled()).thenReturn(false);
        mvc.perform(get(URL).header("Authorization", phone.bearer())).andExpect(jsonPath("$.available").value(false));
        String token = token();
        mvc.perform(put(URL).header("Authorization", phone.bearer()).contentType(MediaType.APPLICATION_JSON).content(body(token, "ANDROID"))).andExpect(status().isOk());
        approval(owner);
        verify(sender, after(QUIET).never()).send(any());
        mvc.perform(delete(URL).header("Authorization", phone.bearer())).andExpect(status().isNoContent());
        assertThat(rows(token)).isZero();
    }
}
