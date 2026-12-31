package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender.OutgoingEmail;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Draft;
import com.setupsworks.marunthagam.modules.notification.api.EmailTemplates.Rendered;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** /platform/email-templates on PostgreSQL 17: staff change the wording, the next email carries it, a business gets nothing. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "spring.mail.host=mail.example.test",
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=eml-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Eml@Platform.test",
        "meno.platform.bootstrap.full-name=Email Staff",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class EmailTemplateIntegrationTest {

    private static final String PATH = "/api/v1/platform/email-templates";

    @Autowired
    MockMvc mvc;
    @Autowired
    EmailSender sender;
    @Autowired
    EmailTemplates templates;
    @MockitoBean
    JavaMailSender smtp;

    @BeforeEach
    void mail() {
        when(smtp.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    private String staff() throws Exception {
        return "Bearer " + JsonPath.read(send(post("/api/v1/platform/auth/login"), null, null,
                "{\"email\":\"eml@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private ResultActions send(MockHttpServletRequestBuilder r, String token, Long version, String body) throws Exception {
        if (token != null) {
            r.header("Authorization", token);
        }
        if (version != null) {
            r.header("If-Match", "\"" + version + "\"");
        }
        return mvc.perform(body == null ? r : r.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String draft(String subject, String body, String button) {
        return "{\"subject\":\"" + subject + "\",\"heading\":\"A heading\",\"body\":\"" + body + "\",\"buttonLabel\":"
                + (button == null ? "null" : "\"" + button + "\"") + "}";
    }

    private String lastSent() throws Exception {
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(smtp, atLeastOnce()).send(sent.capture());
        MimeMessage m = sent.getValue();
        m.saveChanges();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.writeTo(out);
        return out.toString(StandardCharsets.UTF_8).replace("=\r\n", "");
    }

    @Test
    void everyShippedEmailPassesItsOwnRules() {
        List<EmailTemplates.Template> all = templates.list();
        assertThat(all).hasSize(17).noneMatch(EmailTemplates.Template::customised);
        for (EmailTemplates.Template t : all) {
            Rendered r = templates.preview(t.code(), new Draft(t.subject(), t.heading(), t.body(), t.buttonLabel()));
            assertThat(r.subject() + r.html() + r.text()).as(t.code()).doesNotContain("{{", "}}", "\\n");
            assertThat(r.html().contains("href=\"https://marunthagam.example/link\"")).as(t.code()).isEqualTo(t.hasButton());
        }
    }

    @Test
    void savedWordingGoesOutAndResetBringsTheOriginalBack() throws Exception {
        String staff = staff();
        long v = templates.get("PASSWORD_RESET").version();
        send(put(PATH + "/PASSWORD_RESET"), staff, v, draft("New password, {{name}}", "Dear {{name}}, {{minutes}} minutes left.", "Go on"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.customised").value(true)).andExpect(jsonPath("$.version").value(v + 1));
        OutgoingEmail mail = new OutgoingEmail("a@example.test", "Old subject", "Old text")
                .using("PASSWORD_RESET", EmailSender.values("name", "Priya", "minutes", 30), "https://app.example.test/reset");
        assertThat(sender.trySend(mail)).isTrue();
        assertThat(lastSent()).contains("Subject: New password, Priya", "text/plain", "text/html", "Dear Priya, 30 minutes left.", "https://app.example.test/reset")
                .doesNotContain("Old text");

        send(put(PATH + "/PASSWORD_RESET"), staff, v, draft("Too late", "Dear {{name}}, hello.", "Go on")).andExpect(status().isConflict());
        send(post(PATH + "/PASSWORD_RESET/reset"), staff, v + 1, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.customised").value(false)).andExpect(jsonPath("$.subject").value("Reset your Marunthagam password"));
    }

    @Test
    void anUnknownTemplateStillSendsThePlainText() throws Exception {
        assertThat(sender.trySend(new OutgoingEmail("a@example.test", "Plain", "Plain words").using("NOPE", java.util.Map.of()))).isTrue();
        assertThat(lastSent()).contains("Subject: Plain", "Plain words").doesNotContain("text/html");
    }

    @Test
    void wordingThatWouldBreakTheEmailIsRefused() throws Exception {
        String staff = staff();
        long v = templates.get("LICENSE_KEY").version();
        send(put(PATH + "/LICENSE_KEY"), staff, v, draft("Your key", "Here is your key.", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_TEMPLATE_VARIABLE_REQUIRED")).andExpect(jsonPath("$.field").value("body"));
        send(post(PATH + "/LICENSE_KEY/preview"), staff, null, draft("Hi {{who}}", "Key {{licenseKey}}", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_TEMPLATE_VARIABLE_UNKNOWN")).andExpect(jsonPath("$.field").value("subject"));
        send(post(PATH + "/PASSWORD_RESET/preview"), staff, null, draft("Hello", "A long message", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("buttonLabel"));
        send(put(PATH + "/LICENSE_KEY"), staff, null, draft("Your key", "Key {{licenseKey}}", null)).andExpect(status().isPreconditionRequired());
    }

    @Test
    void footerAndTestEmail() throws Exception {
        String staff = staff();
        long v = templates.layout().version();
        send(put(PATH + "/layout"), staff, v, "{\"footerText\":\"Our footer\",\"supportEmail\":\"Help@Example.test\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.supportEmail").value("help@example.test"));
        send(post(PATH + "/TEST_EMAIL/test"), staff, null, "{\"to\":\"me@example.test\",\"draft\":" + draft("Hello there", "A long message", null) + "}")
                .andExpect(status().isNoContent());
        assertThat(lastSent()).contains("Subject: [Test] Hello there", "Our footer", "help@example.test");
        send(get("/api/v1/platform/releases/changes"), staff, null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$..action").value(hasItem("EMAIL_LAYOUT_UPDATE")));
    }

    @Test
    void aBusinessGetsNothing() throws Exception {
        String owner = CrossTenantSupport.signUp(mvc, "eml", "eml-terms").bearer();
        send(get(PATH), owner, null, null).andExpect(status().is4xxClientError());
        send(put(PATH + "/PASSWORD_RESET"), owner, 1L, draft("Hello", "A long message", "Go on")).andExpect(status().is4xxClientError());
        send(get(PATH), null, null, null).andExpect(status().isUnauthorized());
    }
}
