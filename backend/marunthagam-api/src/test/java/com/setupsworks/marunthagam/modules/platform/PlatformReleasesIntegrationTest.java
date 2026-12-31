package com.setupsworks.marunthagam.modules.platform;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * /platform/releases (PLT-39) and /feature-flags on PostgreSQL 17: staff manage flags, channels and the staged desktop
 * rollout; permissions and realms gate every call; a business sees only its own flags and channel; every change is
 * logged. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=release-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Admin@Platform.test",
        "meno.platform.bootstrap.full-name=Test Admin",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class PlatformReleasesIntegrationTest {

    private static final String BASE = "/api/v1/platform/releases";
    private static final String ADMIN_EMAIL = "admin@platform.test";
    private static final String ADMIN_PASSWORD = "platform-pass-123";

    @Autowired
    MockMvc mvc;

    @Autowired
    AdminSql admin;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void flagsResolveByOverrideThenEveryoneThenEarlyAccessAndStayPerBusiness() throws Exception {
        String staff = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        SignedUp a = CrossTenantSupport.signUp(mvc, "flaga", "release-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "flagb", "release-terms");
        String everyone = "pilot.everyone." + suffix();
        String early = "pilot.early." + suffix();
        String off = "pilot.off." + suffix();

        // Validation and duplicates.
        post(staff, BASE + "/flags", flagJson("Bad Code", "x", false, false)).andExpect(status().isBadRequest());
        post(staff, BASE + "/flags", flagJson(everyone, " ", false, false)).andExpect(status().isBadRequest());
        post(staff, BASE + "/flags", flagJson(everyone, "On for all", true, false)).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"1\""));
        post(staff, BASE + "/flags", flagJson(everyone, "On for all", true, false)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_FLAG_EXISTS"));
        post(staff, BASE + "/flags", flagJson(early, "Early only", false, true)).andExpect(status().isCreated());
        post(staff, BASE + "/flags", flagJson(off, "Off for all", false, false)).andExpect(status().isCreated());

        // Everything is off for a new business except the "everyone" flag.
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.channel").value("STABLE"))
                .andExpect(jsonPath("$.flags['" + everyone + "']").value(true))
                .andExpect(jsonPath("$.flags['" + early + "']").value(false))
                .andExpect(jsonPath("$.flags['" + off + "']").value(false));

        // Early access turns on the early flag for A only.
        put(staff, BASE + "/tenants/" + a.tenantId() + "/channel", "{\"channel\":\"EARLY_ACCESS\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.channel").value("EARLY_ACCESS"));
        put(staff, BASE + "/tenants/" + a.tenantId() + "/channel", "{\"channel\":\"NOPE\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PLATFORM_CHANNEL_UNKNOWN"));
        put(staff, BASE + "/tenants/" + UUID.randomUUID() + "/channel", "{\"channel\":\"STABLE\"}")
                .andExpect(status().isNotFound());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.channel").value("EARLY_ACCESS"))
                .andExpect(jsonPath("$.flags['" + early + "']").value(true));
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", b.bearer()))
                .andExpect(jsonPath("$.channel").value("STABLE"))
                .andExpect(jsonPath("$.flags['" + early + "']").value(false));

        // An override beats everything, and only for its business.
        put(staff, BASE + "/flags/" + everyone + "/tenants/" + a.tenantId(), "{\"enabled\":false}")
                .andExpect(status().isNoContent());
        put(staff, BASE + "/flags/" + off + "/tenants/" + a.tenantId(), "{\"enabled\":true}")
                .andExpect(status().isNoContent());
        put(staff, BASE + "/flags/" + off + "/tenants/" + UUID.randomUUID(), "{\"enabled\":true}")
                .andExpect(status().isNotFound());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.flags['" + everyone + "']").value(false))
                .andExpect(jsonPath("$.flags['" + off + "']").value(true));
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", b.bearer()))
                .andExpect(jsonPath("$.flags['" + everyone + "']").value(true))
                .andExpect(jsonPath("$.flags['" + off + "']").value(false));
        get(staff, BASE + "/flags/" + off + "/tenants").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].tenantId").value(a.tenantId().toString()));

        // Clearing the override falls back to the rule; clearing twice is a 404.
        mvc.perform(MockMvcRequestBuilders.delete(BASE + "/flags/" + off + "/tenants/" + a.tenantId())
                .header("Authorization", bearer(staff))).andExpect(status().isNoContent());
        mvc.perform(MockMvcRequestBuilders.delete(BASE + "/flags/" + off + "/tenants/" + a.tenantId())
                .header("Authorization", bearer(staff))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PLATFORM_OVERRIDE_NOT_FOUND"));
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", a.bearer()))
                .andExpect(jsonPath("$.flags['" + off + "']").value(false));

        // Changing a flag needs its version.
        put(staff, BASE + "/flags/" + off, flagBody("Off for all", true, false), null)
                .andExpect(status().isPreconditionRequired());
        put(staff, BASE + "/flags/" + off, flagBody("Now on", true, false), "\"1\"").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\"")).andExpect(jsonPath("$.enabled").value(true));
        put(staff, BASE + "/flags/" + off, flagBody("Stale", false, false), "\"1\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        put(staff, BASE + "/flags/nope.nope", flagBody("x", false, false), "\"1\"").andExpect(status().isNotFound());

        // A business finds nobody else's rows: it cannot reach the console, and its own list never shows others.
        mvc.perform(MockMvcRequestBuilders.get(BASE + "/flags").header("Authorization", a.bearer())).andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags").header("Authorization", bearer(staff))).andExpect(status().isForbidden());

        get(staff, BASE + "/tenants?q=" + a.tenantId()).andExpect(status().isOk());
        get(staff, BASE + "/changes").andExpect(jsonPath("$.items[0].staffName").value("Test Admin"))
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.greaterThan(5)));
    }

    @Test
    void desktopReleasesMoveThroughTheStagesCanBeHaltedAndResumed() throws Exception {
        String staff = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String version = "9." + (int) (Math.random() * 900 + 100) + ".1";

        get(staff, BASE + "/options").andExpect(jsonPath("$.stages[0]").value(5))
                .andExpect(jsonPath("$.stages[2]").value(100)).andExpect(jsonPath("$.channels[0].code").value("STABLE"));
        post(staff, BASE + "/desktop-releases", "{\"appVersion\":\"v1\",\"channel\":\"STABLE\"}")
                .andExpect(status().isBadRequest());
        post(staff, BASE + "/desktop-releases", "{\"appVersion\":\"" + version + "\",\"channel\":\"NOPE\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PLATFORM_CHANNEL_UNKNOWN"));
        String created = post(staff, BASE + "/desktop-releases",
                "{\"appVersion\":\"" + version + "\",\"channel\":\"STABLE\",\"notes\":\"First cut\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.rolloutPercent").value(0)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        post(staff, BASE + "/desktop-releases", "{\"appVersion\":\"" + version + "\",\"channel\":\"STABLE\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLATFORM_RELEASE_EXISTS"));
        String url = BASE + "/desktop-releases/" + id;

        // Only a rolling-out release can be halted; a halted one can't advance until resumed.
        action(staff, url + "/halt", "{\"reason\":\"crashes\"}", "\"1\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_RELEASE_NOT_HALTABLE"));
        action(staff, url + "/advance", null, null).andExpect(status().isPreconditionRequired());
        action(staff, url + "/advance", null, "\"1\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ROLLING_OUT")).andExpect(jsonPath("$.rolloutPercent").value(5));
        action(staff, url + "/advance", null, "\"1\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        action(staff, url + "/halt", "{\"reason\":\"x\"}", "\"2\"").andExpect(status().isBadRequest());
        action(staff, url + "/halt", "{\"reason\":\"Crash spike\"}", "\"2\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HALTED")).andExpect(jsonPath("$.haltReason").value("Crash spike"))
                .andExpect(jsonPath("$.rolloutPercent").value(5));
        action(staff, url + "/advance", null, "\"3\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_RELEASE_NOT_ADVANCEABLE"));
        action(staff, url + "/resume", null, "\"3\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ROLLING_OUT")).andExpect(jsonPath("$.haltReason").doesNotExist());
        action(staff, url + "/resume", null, "\"4\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_RELEASE_NOT_HALTED"));
        action(staff, url + "/advance", null, "\"4\"").andExpect(jsonPath("$.rolloutPercent").value(25));
        action(staff, url + "/advance", null, "\"5\"").andExpect(jsonPath("$.status").value("COMPLETE"))
                .andExpect(jsonPath("$.rolloutPercent").value(100));
        action(staff, url + "/advance", null, "\"6\"").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_RELEASE_NOT_ADVANCEABLE"));
        action(staff, BASE + "/desktop-releases/" + UUID.randomUUID() + "/advance", null, "\"1\"")
                .andExpect(status().isNotFound());

        get(staff, BASE + "/desktop-releases").andExpect(jsonPath("$.items[0].appVersion").value(version));
        get(staff, BASE + "/changes").andExpect(jsonPath("$.items[0].action").value("RELEASE_ADVANCE"));
    }

    @Test
    void viewOnlyStaffReadButCannotChangeAndNobodyElseGetsIn() throws Exception {
        String email = "viewer-" + UUID.randomUUID() + "@platform.test";
        staffWith(email, "platform.release.view");
        String viewer = login(email, "staff-pass-12345");
        String noPermission = "none-" + UUID.randomUUID() + "@platform.test";
        staffWith(noPermission, "platform.reference.view");
        String none = login(noPermission, "staff-pass-12345");

        get(viewer, BASE + "/flags").andExpect(status().isOk());
        get(viewer, BASE + "/options").andExpect(status().isOk());
        get(viewer, BASE + "/desktop-releases").andExpect(status().isOk());
        post(viewer, BASE + "/flags", flagJson("pilot.denied." + suffix(), "Denied", false, false))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        post(viewer, BASE + "/desktop-releases", "{\"appVersion\":\"1.0.0\",\"channel\":\"STABLE\"}")
                .andExpect(status().isForbidden());
        get(none, BASE + "/flags").andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get(BASE + "/flags")).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/feature-flags")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String flagJson(String code, String name, boolean enabled, boolean early) {
        return "{\"code\":\"%s\",\"name\":\"%s\",\"enabled\":%s,\"earlyAccessEnabled\":%s}".formatted(code, name,
                enabled, early);
    }

    private static String flagBody(String name, boolean enabled, boolean early) {
        return "{\"name\":\"%s\",\"enabled\":%s,\"earlyAccessEnabled\":%s}".formatted(name, enabled, early);
    }

    private ResultActions get(String token, String url) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(url).header("Authorization", bearer(token)));
    }

    private ResultActions post(String token, String url, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions put(String token, String url, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions put(String token, String url, String body, String ifMatch) throws Exception {
        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.put(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private ResultActions action(String token, String url, String body, String ifMatch) throws Exception {
        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.post(url).header("Authorization", bearer(token));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (ifMatch != null) {
            req.header("If-Match", ifMatch);
        }
        return mvc.perform(req);
    }

    private void staffWith(String email, String permission) {
        UUID id = UUID.randomUUID();
        admin.jdbc().update("""
                insert into platform_user (id, email, full_name, password_hash, created_at, updated_at)
                values (?, ?, 'Staff', ?, now(), now())""", id, email, passwordEncoder.encode("staff-pass-12345"));
        admin.jdbc().update("insert into platform_user_permission (user_id, permission_code) values (?, ?)", id,
                permission);
    }

    private String login(String email, String password) throws Exception {
        String json = mvc.perform(MockMvcRequestBuilders.post("/api/v1/platform/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.accessToken");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
