package com.setupsworks.marunthagam.modules.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.SmsSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** SMS integration (NTF-04): DLT registration, registered templates, switching on, test sends and recent results, permissions and cross-tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms", "meno.sms.dlt.test-gap-seconds=2" })
@AutoConfigureMockMvc
class SmsIntegrationIntegrationTest {

    private static final String BASE = "/api/v1/sms";
    private static final String TEMPLATE = "{\"purpose\":\"STOCK_AVAILABLE\",\"name\":\"Stock arrived\",\"dltTemplateId\":\"1107160000000000001\",\"category\":\"SERVICE_IMPLICIT\",\"body\":\"Dear customer, {#var#} is now available at {#var#}. Please visit us.\",\"active\":true}";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @MockitoBean
    SmsSender transport;

    @Test
    void aBusinessRegistersItsDltDetailsAndTemplatesSwitchesSmsOnAndSeesTheResults() throws Exception {
        reset(transport);
        SignedUp a = CrossTenantSupport.signUp(mvc, "smsint", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "smsintb", "items-terms");

        call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.transportAvailable").value(false)).andExpect(jsonPath("$.setting.enabled").value(false)).andExpect(jsonPath("$.setting.version").value(0))
                .andExpect(jsonPath("$.templates.length()").value(0)).andExpect(jsonPath("$.purposes.length()").value(4)).andExpect(jsonPath("$.categories.length()").value(4)).andExpect(jsonPath("$.variableMax").value(30));

        // Settings rules, one code each.
        settings(a, 0, "{\"enabled\":false,\"senderId\":\"ab\",\"entityId\":\"1234567890123\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_SENDER_INVALID"));
        settings(a, 0, "{\"enabled\":false,\"senderId\":\"MENOHQ\",\"entityId\":\"12ab\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_ENTITY_INVALID"));
        settings(a, 0, "{\"enabled\":true,\"senderId\":\"MENOHQ\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_SETUP_INCOMPLETE"));
        settings(a, 0, "{\"enabled\":true,\"senderId\":\"MENOHQ\",\"entityId\":\"1234567890123\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SMS_NO_TEMPLATE"));

        // Template rules.
        template(a, TEMPLATE.replace("STOCK_AVAILABLE", "BOGUS")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_PURPOSE_INVALID"));
        template(a, TEMPLATE.replace("SERVICE_IMPLICIT", "NEWS")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_CATEGORY_INVALID"));
        template(a, TEMPLATE.replace("1107160000000000001", "abc")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_TEMPLATE_ID_INVALID"));
        template(a, TEMPLATE.replace("Stock arrived", "x")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_NAME_INVALID"));
        template(a, TEMPLATE.replaceAll("\"body\":\"[^\"]*\"", "\"body\":\"hi\"")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_BODY_INVALID"));
        String created = template(a, TEMPLATE).andExpect(status().isCreated()).andExpect(jsonPath("$.variables").value(2)).andExpect(jsonPath("$.purposeLabel").value("A medicine a customer asked for is in stock")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        template(a, TEMPLATE).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SMS_TEMPLATE_DUPLICATE"));
        template(a, TEMPLATE.replace("1107160000000000001", "1107160000000000002")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SMS_TEMPLATE_DUPLICATE"));

        // Switch on: the header is stored in capitals, a stale version is refused, an equal save changes nothing.
        settings(a, 3, "{\"enabled\":true,\"senderId\":\"menohq\",\"entityId\":\"1234567890123\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        settings(a, 0, "{\"enabled\":true,\"senderId\":\"menohq\",\"entityId\":\"1234567890123\"}").andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.senderId").value("MENOHQ")).andExpect(jsonPath("$.version").value(1));
        settings(a, 1, "{\"enabled\":true,\"senderId\":\"MENOHQ\",\"entityId\":\"1234567890123\"}").andExpect(jsonPath("$.version").value(1));
        // The only live template can't be switched off while SMS is on.
        template(a, TEMPLATE.replace("\"active\":true", "\"active\":false"), id, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SMS_LAST_TEMPLATE"));

        // Test sends: no transport, bad mobile, then a real send through the transport with the registration and the rendered text.
        test(a, id, "9876543210").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SMS_NO_TRANSPORT"));
        when(transport.enabled()).thenReturn(true);
        test(a, id, "12345").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SMS_MOBILE_INVALID"));
        test(a, id, "9876543210").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT"));
        ArgumentCaptor<SmsSender.OutgoingSms> sent = ArgumentCaptor.forClass(SmsSender.OutgoingSms.class);
        verify(transport, times(1)).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("+919876543210");
        assertThat(sent.getValue().text()).isEqualTo("Dear customer, Sample is now available at Sample. Please visit us.");
        assertThat(sent.getValue().senderId()).isEqualTo("MENOHQ");
        assertThat(sent.getValue().entityId()).isEqualTo("1234567890123");
        assertThat(sent.getValue().templateId()).isEqualTo("1107160000000000001");
        test(a, id, "9876543210").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("SMS_TEST_TOO_SOON"));
        Thread.sleep(2200);
        doThrow(new IllegalStateException("The SMS gateway answered 500.")).when(transport).send(any());
        test(a, id, "9876543210").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FAILED")).andExpect(jsonPath("$.error").value("The SMS gateway answered 500."));
        call(get(BASE), a).andExpect(jsonPath("$.transportAvailable").value(true)).andExpect(jsonPath("$.setting.lastStatus").value("FAILED")).andExpect(jsonPath("$.setting.lastError").value("The SMS gateway answered 500."))
                .andExpect(jsonPath("$.recent.length()").value(2)).andExpect(jsonPath("$.recent[0].sentTo").value("******3210")).andExpect(jsonPath("$.recent[1].status").value("SENT")).andExpect(jsonPath("$.templates[0].active").value(true));
        // The number is never stored in the clear.
        assertThat(count(a, "select count(*) from sms_log where sent_to like '%9876543210%'")).isZero();
        assertThat(count(a, "select count(*) from audit_log where entity_type in ('SMS_SETTING', 'SMS_TEMPLATE')")).isEqualTo(4);

        // Changing a template needs its version; switching SMS off then lets the template be switched off.
        template(a, TEMPLATE.replace("Stock arrived", "Stock is in"), id, 9).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        template(a, TEMPLATE.replace("Stock arrived", "Stock is in"), id, 0).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Stock is in")).andExpect(jsonPath("$.version").value(1));
        settings(a, 1, "{\"enabled\":false,\"senderId\":\"MENOHQ\",\"entityId\":\"1234567890123\"}").andExpect(jsonPath("$.enabled").value(false));
        template(a, TEMPLATE.replace("\"active\":true", "\"active\":false"), id, 1).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        test(a, id, "9876543210").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SMS_TEMPLATE_OFF"));

        // Permissions: a pharmacist sees nothing of it.
        String ph = staff(a, "PHARMACIST");
        mvc.perform(get(BASE).header("Authorization", ph)).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/templates").header("Authorization", ph).contentType(MediaType.APPLICATION_JSON).content(TEMPLATE)).andExpect(status().isForbidden());

        // Another tenant sees none of it and can't touch it.
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.templates.length()").value(0)).andExpect(jsonPath("$.setting.version").value(0)).andExpect(jsonPath("$.recent.length()").value(0));
        template(b, TEMPLATE, id, 0).andExpect(status().isNotFound());
        test(b, id, "9876543210").andExpect(status().isNotFound());
        // The same DLT template id is free in another business.
        template(b, TEMPLATE).andExpect(status().isCreated());
    }

    private ResultActions settings(SignedUp who, long version, String json) throws Exception {
        return mvc.perform(put(BASE + "/settings").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions template(SignedUp who, String json) throws Exception {
        return mvc.perform(post(BASE + "/templates").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions template(SignedUp who, String json, String id, long version) throws Exception {
        return mvc.perform(put(BASE + "/templates/" + id).header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions test(SignedUp who, String id, String to) throws Exception {
        return mvc.perform(post(BASE + "/test").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content("{\"templateId\":\"" + id + "\",\"to\":\"" + to + "\"}"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
