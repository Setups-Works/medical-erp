package com.setupsworks.marunthagam.modules.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Data residency and leaving Marunthagam (PLT-37) on PostgreSQL 17: where data lives, the request, full export, cooling-off, erasure, kept-by-law records and the certificate. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=sp-terms",
        "meno.residency.provider=Test cloud",
        "meno.residency.data-region=centralindia",
        "meno.residency.backup-region=southindia",
        "meno.residency.storage-region=us-east-1",
        "meno.residency.cooling-off-days=0"
})
@AutoConfigureMockMvc
class DataResidencyIntegrationTest {

    private static final String URL = "/api/v1/data-residency";
    private static final String PASS = "tenant-pass-123";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer) throws Exception {
        return mvc.perform(req.header("Authorization", bearer));
    }

    private ResultActions login(String email, String device) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).header("User-Agent", device).with(r -> {
            r.setRemoteAddr("10.4.4.4");
            return r;
        }).content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, PASS)));
    }

    private String staff(SignedUp owner, String role) {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode(PASS), "Staff " + role, Set.of(role), Instant.now())));
        return email;
    }

    private String bearer(String email) throws Exception {
        return "Bearer " + JsonPath.read(login(email, "StaffBrowser/1.0").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private static String req(UUID id, String reason) {
        return "{\"id\":\"%s\",\"reason\":\"%s\"}".formatted(id, reason);
    }

    @Test
    void aBusinessLeavesWithAnExportAndACertificateThatListsWhatTheLawKeeps() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "exit1", "sp-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "exit2", "sp-terms");
        String b = owner.bearer();

        String status = call(get(URL), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.locations[?(@.key=='database')].verdict").value(org.hamcrest.Matchers.contains("IN_INDIA")))
                .andExpect(jsonPath("$.locations[?(@.key=='backups')].verdict").value(org.hamcrest.Matchers.contains("IN_INDIA")))
                .andExpect(jsonPath("$.locations[?(@.key=='files')].verdict").value(org.hamcrest.Matchers.contains("OUTSIDE_INDIA")))
                .andExpect(jsonPath("$.residencyOk").value(false)).andExpect(jsonPath("$.provider").value("Test cloud")).andExpect(jsonPath("$.rules.length()").value(3))
                .andExpect(jsonPath("$.rules[?(@.code=='GST_RECORDS')].years").value(org.hamcrest.Matchers.contains(6))).andExpect(jsonPath("$.exit").doesNotExist()).andExpect(jsonPath("$.canManage").value(true))
                .andExpect(jsonPath("$.erases[0]").isNotEmpty()).andReturn().getResponse().getContentAsString();
        String phrase = JsonPath.read(status, "$.confirmPhrase");

        // Data of the business: a customer's health record (erased) and a voucher (kept by law).
        UUID party = Uuids.v7();
        UUID voucher = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'CUSTOMER', 'Ravi', true, ?, ?)", party, owner.tenantId(), now, now);
            jdbc.update("insert into customer_health (id, tenant_id, party_id, payload_ciphertext, payload_nonce, wrapped_data_key, wrapping_key_id, created_at, updated_at) values (?, ?, ?, decode('0102','hex'), decode('000102030405060708090a0b','hex'), decode('0a0b','hex'), 'k', ?, ?)", Uuids.v7(), owner.tenantId(), party, now, now);
            jdbc.update("insert into voucher (id, tenant_id, voucher_type, voucher_date, source_type, source_id, total, created_at, updated_at) values (?, ?, 'SALES', date '2025-04-10', 'SALES_INVOICE', ?, 100, ?, ?)", voucher, owner.tenantId(), Uuids.v7(), now, now);
            return null;
        });

        // Nothing to finish yet; the request needs a short reason.
        call(post(URL + "/exit/" + Uuids.v7() + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"x\"}"), b).andExpect(status().isNotFound());
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(Uuids.v7(), "x".repeat(501))), b).andExpect(status().isBadRequest());
        UUID id = Uuids.v7();
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(id, "Closing the shop")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("REQUESTED")).andExpect(jsonPath("$.reason").value("Closing the shop"));
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(id, "Closing the shop")), b).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id.toString()));
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(Uuids.v7(), "again")), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DATA_EXIT_OPEN"));
        call(get(URL), b).andExpect(jsonPath("$.exit.id").value(id.toString())).andExpect(jsonPath("$.history.length()").value(1));

        // Erasing needs the exact name, then the export.
        call(post(URL + "/exit/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"wrong\"}"), b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("confirm"));
        call(post(URL + "/exit/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"%s\"}".formatted(phrase)), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DATA_EXIT_NO_EXPORT"));
        call(get(URL + "/exit/" + id + "/export"), b).andExpect(status().isConflict());
        call(post(URL + "/exit/" + id + "/export"), b).andExpect(status().isOk()).andExpect(jsonPath("$.exportName").value(org.hamcrest.Matchers.endsWith(".zip"))).andExpect(jsonPath("$.exportFiles").value(org.hamcrest.Matchers.greaterThan(0)));
        byte[] zip = call(get(URL + "/exit/" + id + "/export"), b).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        java.util.Set<String> names = new java.util.HashSet<>();
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (java.util.zip.ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                names.add(e.getName());
            }
        }
        assertThat(names).contains("manifest.csv").hasSizeGreaterThan(1);

        // Cooling-off: not before the date.
        TenantContext.runAsSystem(() -> jdbc.update("update tenant_exit set erase_after = current_date + 3 where id = ?", id));
        call(post(URL + "/exit/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"%s\"}".formatted(phrase)), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DATA_EXIT_COOLING_OFF"));
        call(get(URL), b).andExpect(jsonPath("$.exit.coolingOff").value(true));
        TenantContext.runAsSystem(() -> jdbc.update("update tenant_exit set erase_after = current_date - 1 where id = ?", id));

        // Another business cannot see, export or finish this request.
        call(get(URL), other.bearer()).andExpect(jsonPath("$.exit").doesNotExist());
        call(post(URL + "/exit/" + id + "/export"), other.bearer()).andExpect(status().isNotFound());
        call(post(URL + "/exit/" + id + "/cancel"), other.bearer()).andExpect(status().isNotFound());
        call(get(URL + "/exit/" + id + "/certificate"), other.bearer()).andExpect(status().isNotFound());

        // Erase: the health record goes, the voucher stays and is named with its rule; sign-ins close.
        String cert = call(post(URL + "/exit/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"%s\"}".formatted(phrase)), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(org.hamcrest.Matchers.startsWith("EXIT/")))
                .andExpect(jsonPath("$.erased[?(@.code=='CUSTOMER_HEALTH')].records").value(org.hamcrest.Matchers.contains(1)))
                .andExpect(jsonPath("$.kept[?(@.ruleCode=='BOOKS_OF_ACCOUNT')].records").value(org.hamcrest.Matchers.contains(1)))
                .andExpect(jsonPath("$.kept[?(@.ruleCode=='BOOKS_OF_ACCOUNT')].keepUntil").value(org.hamcrest.Matchers.contains("2033-04-10")))
                .andExpect(jsonPath("$.usersClosed").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1))).andReturn().getResponse().getContentAsString();
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from customer_health where tenant_id = ?", Long.class, owner.tenantId()))).isZero();
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from voucher where id = ?", Long.class, voucher))).isEqualTo(1L);
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from tenant_exit where id = ? and status = 'COMPLETED' and export_bytes is null", Long.class, id))).isEqualTo(1L);
        assertThat((String) JsonPath.read(cert, "$.businessName")).isEqualTo(phrase);
        call(get(URL + "/exit/" + id + "/certificate"), b).andExpect(status().isOk()).andExpect(jsonPath("$.number").value((String) JsonPath.read(cert, "$.number")));
        byte[] pdf = call(get(URL + "/exit/" + id + "/certificate.pdf"), b).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        // The certificate is the record that stays: a second finish returns it, a new request is refused, nobody can sign in.
        call(post(URL + "/exit/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"%s\"}".formatted(phrase)), b).andExpect(status().isOk()).andExpect(jsonPath("$.number").value((String) JsonPath.read(cert, "$.number")));
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(Uuids.v7(), "again")), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DATA_EXIT_DONE"));
        login(owner.email(), "AfterExit/1.0").andExpect(status().is4xxClientError()).andExpect(r -> assertThat(r.getResponse().getContentAsString()).doesNotContain("accessToken"));
        assertThat((Long) TenantContext.callAsSystem(() -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'TENANT_EXIT'", Long.class, owner.tenantId()))).isGreaterThanOrEqualTo(4L);
    }

    @Test
    void anOpenRequestCanBeCancelledAndAnotherStarted() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "exit3", "sp-terms");
        String b = owner.bearer();
        UUID id = Uuids.v7();
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(id, "Testing")), b).andExpect(status().isCreated());
        call(post(URL + "/exit/" + id + "/cancel"), b).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        call(post(URL + "/exit/" + id + "/cancel"), b).andExpect(status().isConflict());
        call(post(URL + "/exit/" + id + "/export"), b).andExpect(status().isConflict());
        call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(Uuids.v7(), "")), b).andExpect(status().isCreated());
        call(get(URL), b).andExpect(jsonPath("$.history.length()").value(2));
    }

    @Test
    void permissionsFollowTheExitPermissions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "exit4", "sp-terms");
        String billing = bearer(staff(owner, "BILLING_OPERATOR"));
        String admin = bearer(staff(owner, "ADMIN"));
        call(get(URL), "Bearer none").andExpect(status().isUnauthorized());
        call(get(URL), billing).andExpect(status().isForbidden());
        call(get(URL), admin).andExpect(status().isOk()).andExpect(jsonPath("$.canManage").value(false)).andExpect(jsonPath("$.confirmPhrase").doesNotExist());
        UUID id = Uuids.v7();
        for (String t : new String[] { billing, admin }) {
            call(post(URL + "/exit").contentType(MediaType.APPLICATION_JSON).content(req(id, "x")), t).andExpect(status().isForbidden());
            call(post(URL + "/exit/" + id + "/export"), t).andExpect(status().isForbidden());
            call(post(URL + "/exit/" + id + "/cancel"), t).andExpect(status().isForbidden());
            call(post(URL + "/exit/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content("{\"confirm\":\"x\"}"), t).andExpect(status().isForbidden());
        }
    }
}
