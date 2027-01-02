package com.setupsworks.marunthagam.modules.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.auth.service.AuthService;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;

/** MF-03 on PostgreSQL: the phone app's session, and that no browser can get its refresh token. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=app-terms"
})
@AutoConfigureMockMvc
class AppSessionIntegrationTest {

    private static final String PASSWORD = "tenant-pass-123";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void signsInWithTheTokenInTheBodyAndNoCookie() throws Exception {
        SignedUp owner = signUp("appin");
        String json = appLogin(owner).andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.id").value(owner.userId().toString()))
                .andExpect(jsonPath("$.refreshExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$.idleMinutes").value(0))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + JsonPath.read(json, "$.accessToken")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(owner.email()));

        // Only the hash is stored, marked as the app's.
        String raw = JsonPath.read(json, "$.refreshToken");
        List<String> stored = TenantContext.callAsSystem(() -> jdbc.queryForList("select channel from refresh_token where token_hash = ?", String.class, AuthService.hash(raw)));
        assertThat(stored).containsExactly("APP");
        Integer plain = TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from refresh_token where token_hash = ?", Integer.class, raw));
        assertThat(plain).isZero();
    }

    @Test
    void wrongPasswordLooksTheSameAsOnTheWeb() throws Exception {
        SignedUp owner = signUp("appwrong");
        appLogin(owner.email(), "wrong-password").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
        appLogin("", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        post("/api/v1/auth/app/refresh", "{}").andExpect(status().isBadRequest());
    }

    @Test
    void rotatesOnEachUseAndReuseEndsTheWholeSession() throws Exception {
        SignedUp owner = signUp("approt");
        String first = token(appLogin(owner));
        String otherPhone = token(appLogin(owner));
        String second = token(appRefresh(first).andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie")));
        String third = token(appRefresh(second).andExpect(status().isOk()));
        assertThat(List.of(first, second, third)).doesNotHaveDuplicates();

        appRefresh(first).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REFRESH_REUSED"));
        appRefresh(third).andExpect(status().isUnauthorized());
        // Only that sign-in ends; the person's other phone stays.
        appRefresh(otherPhone).andExpect(status().isOk());
    }

    @Test
    void signOutEndsThisPhoneAndSignOutEverywhereEndsAll() throws Exception {
        SignedUp owner = signUp("appout");
        SignedUp other = signUp("appoutother");
        String phone = token(appLogin(owner));
        String tablet = token(appLogin(owner));
        Cookie browser = webLogin(owner);
        String otherBusiness = token(appLogin(other));

        post("/api/v1/auth/app/logout", body(phone)).andExpect(status().isNoContent()).andExpect(header().doesNotExist("Set-Cookie"));
        post("/api/v1/auth/app/logout", body(phone)).andExpect(status().isNoContent());
        appRefresh(phone).andExpect(status().isUnauthorized());
        tablet = token(appRefresh(tablet).andExpect(status().isOk()));

        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/logout-all").header("Authorization", owner.bearer())).andExpect(status().isNoContent());
        appRefresh(tablet).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/refresh").cookie(browser)).andExpect(status().isUnauthorized());
        appRefresh(otherBusiness).andExpect(status().isOk());
    }

    @Test
    void aBrowserIsRefusedAndNeverSeesTheToken() throws Exception {
        SignedUp owner = signUp("appweb");
        String phone = token(appLogin(owner));
        for (String path : new String[] {"login", "refresh", "logout"}) {
            String content = path.equals("login") ? credentials(owner.email(), PASSWORD) : body(phone);
            for (String[] h : new String[][] {{"Origin", "https://app.example.com"}, {"Sec-Fetch-Site", "same-origin"}, {"Sec-Fetch-Mode", "cors"}}) {
                String answer = mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/app/" + path)
                                .contentType(MediaType.APPLICATION_JSON).content(content).header(h[0], h[1]))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_APP_ONLY"))
                        .andReturn().getResponse().getContentAsString();
                assertThat(answer).doesNotContain("refreshToken");
            }
        }
        // The refused calls used nothing up.
        appRefresh(phone).andExpect(status().isOk());

        // The web's own sign-in and refresh still keep the token in the cookie only.
        var web = mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials(owner.email(), PASSWORD)))
                .andExpect(status().isOk()).andExpect(cookie().httpOnly("meno_refresh", true)).andExpect(jsonPath("$.refreshToken").doesNotExist()).andReturn();
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/refresh").cookie(web.getResponse().getCookie("meno_refresh")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    @Test
    void aTokenWorksOnlyTheWayItWasGivenOut() throws Exception {
        SignedUp owner = signUp("appchannel");
        Cookie browser = webLogin(owner);
        String phone = token(appLogin(owner));
        appRefresh(browser.getValue()).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REFRESH_INVALID"));
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/refresh").cookie(new Cookie("meno_refresh", phone)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REFRESH_INVALID"));
        // A cookie alone gets nothing from the app's address.
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/app/refresh").contentType(MediaType.APPLICATION_JSON).content("{}").cookie(browser))
                .andExpect(status().isBadRequest());
        // Both still work where they belong.
        appRefresh(phone).andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/refresh").cookie(browser)).andExpect(status().isOk());
    }

    @Test
    void anotherBusinessCannotSeeOrEndThePhonesSession() throws Exception {
        SignedUp mine = signUp("appmine");
        SignedUp other = signUp("appother");
        String phone = token(appLogin(mine));
        String sessions = mvc.perform(get("/api/v1/auth/sessions").header("Authorization", mine.bearer())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(sessions, "$.items[*].id");
        assertThat(ids).hasSizeGreaterThanOrEqualTo(2);
        String others = mvc.perform(get("/api/v1/auth/sessions").header("Authorization", other.bearer())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        for (String id : ids) {
            assertThat(others).doesNotContain(id);
            mvc.perform(delete("/api/v1/auth/sessions/" + id).header("Authorization", other.bearer())).andExpect(status().isNotFound());
        }
        String json = appRefresh(phone).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(json, "$.user.tenantId")).isEqualTo(mine.tenantId().toString());
    }

    @Test
    void thePhoneFindsItsOwnSessionInTheListAndNobodyElses() throws Exception {
        SignedUp mine = signUp("appcurrent");
        SignedUp other = signUp("appcurrentother");
        appLogin(mine);
        String phone = appLogin(mine).andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + JsonPath.read(phone, "$.accessToken");
        String json = mvc.perform(get("/api/v1/auth/sessions").header("Authorization", bearer)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> current = JsonPath.read(json, "$.items[?(@.current == true)].id");
        assertThat(current).hasSize(1);
        assertThat(JsonPath.<List<String>>read(json, "$.items[*].id")).hasSizeGreaterThanOrEqualTo(3);

        // It really is this phone's: ending it ends this phone's refresh token.
        mvc.perform(delete("/api/v1/auth/sessions/" + current.getFirst()).header("Authorization", other.bearer())).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/auth/sessions/" + current.getFirst()).header("Authorization", bearer)).andExpect(status().isNoContent());
        appRefresh(JsonPath.read(phone, "$.refreshToken")).andExpect(status().isUnauthorized());
    }

    @Test
    void sendsTheBusinessesIdleLimitAndHoldsTheSessionToIt() throws Exception {
        SignedUp owner = signUp("appidle");
        mvc.perform(MockMvcRequestBuilders.put("/api/v1/security-policy").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"minPasswordLength\":10,\"idleMinutes\":30,\"sessionMaxHours\":0,\"mfaRoles\":[],\"mfaGraceDays\":0}")).andExpect(status().isOk());
        ResultActions in = appLogin(owner).andExpect(status().isOk()).andExpect(jsonPath("$.idleMinutes").value(30));
        String phone = token(in);
        TenantContext.runAsSystem(() -> jdbc.update("update refresh_token set created_at = created_at - interval '31 minutes' where token_hash = ?", AuthService.hash(phone)));
        appRefresh(phone).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_SESSION_IDLE"));
    }

    private SignedUp signUp(String label) throws Exception {
        return CrossTenantSupport.signUp(mvc, label, "app-terms");
    }

    private ResultActions appLogin(SignedUp who) throws Exception {
        return appLogin(who.email(), PASSWORD);
    }

    private ResultActions appLogin(String identifier, String password) throws Exception {
        return post("/api/v1/auth/app/login", credentials(identifier, password));
    }

    private ResultActions appRefresh(String token) throws Exception {
        return post("/api/v1/auth/app/refresh", body(token));
    }

    private Cookie webLogin(SignedUp who) throws Exception {
        return post("/api/v1/auth/login", credentials(who.email(), PASSWORD)).andExpect(status().isOk()).andReturn().getResponse().getCookie("meno_refresh");
    }

    private ResultActions post(String path, String json) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String credentials(String identifier, String password) {
        return "{\"identifier\":\"" + identifier + "\",\"password\":\"" + password + "\"}";
    }

    private static String body(String token) {
        return "{\"refreshToken\":\"" + token + "\"}";
    }

    private static String token(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.refreshToken");
    }
}
