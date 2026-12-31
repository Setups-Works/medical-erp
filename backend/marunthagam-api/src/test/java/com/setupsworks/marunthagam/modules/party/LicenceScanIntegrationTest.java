package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import com.setupsworks.marunthagam.modules.party.service.LicenceReminderService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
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

/**
 * Party licence scans and expiry reminders (PTY-19) on PostgreSQL 17: only PDF / JPEG / PNG, nothing visible to another
 * business, one reminder per licence and reminder day. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class LicenceScanIntegrationTest {

    private static final String PATH = "/api/v1/parties/{partyId}/licences/{licenceId}/scan";
    private static final byte[] PDF = "%PDF-1.4 synthetic".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    @Autowired
    LicenceReminderService reminders;

    @Test
    void uploadedDownloadedAndHiddenFromAnotherBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lic1", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "lic2", "items-terms");
        String url = licenceUrl(owner, LocalDate.now().plusYears(2));

        mvc.perform(get(url).header("Authorization", owner.bearer())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_LICENCE_SCAN_NOT_FOUND"));
        upload(url, owner, "not a scan".getBytes()).andExpect(status().isBadRequest());
        upload(url, owner, PDF).andExpect(status().isNoContent());
        byte[] back = mvc.perform(get(url).header("Authorization", owner.bearer())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(back).isEqualTo(PDF);

        mvc.perform(get(url).header("Authorization", stranger.bearer())).andExpect(status().isNotFound());
        upload(url, stranger, PDF).andExpect(status().isNotFound());
    }

    @Test
    void remindsOncePerLicenceAndDay() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "lic3", "items-terms");
        licenceUrl(owner, LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(10));

        int first = TenantContext.callAs(owner.tenantId(), owner.userId(), reminders::remind);
        int again = TenantContext.callAs(owner.tenantId(), owner.userId(), reminders::remind);

        assertThat(first).isEqualTo(1);
        assertThat(again).isZero();
        Integer notices = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from notification where tenant_id = ? and kind = 'LICENCE_EXPIRY'", Integer.class,
                owner.tenantId()));
        assertThat(notices).isEqualTo(1);
    }

    private ResultActions upload(String url, SignedUp who, byte[] bytes) throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, url)
                .file(new MockMultipartFile("file", "licence.pdf", "application/pdf", bytes))
                .header("Authorization", who.bearer()));
    }

    /** A synthetic supplier with one FSSAI licence valid until {@code validTo}; returns that licence's scan URL. */
    private String licenceUrl(SignedUp who, LocalDate validTo) throws Exception {
        String body = """
                {"name":"Alpha Distributors","kind":"DISTRIBUTOR","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","mobile":"9876543210"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}],
                 "licences":[{"kind":"FSSAI","number":"12345678901234","validTo":"%s"}]}""".formatted(validTo);
        String res = mvc.perform(post("/api/v1/suppliers").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", who.bearer())).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        String id = JsonPath.read(res, "$.id");
        UUID licence = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(
                "select id from party_licence where party_id = ?", UUID.class, UUID.fromString(id)));
        return PATH.replace("{partyId}", id).replace("{licenceId}", licence.toString());
    }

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
}
