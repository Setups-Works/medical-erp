package com.setupsworks.marunthagam.modules.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Audit report (/reports/audit, PLT-12) on PostgreSQL 17: writes in other modules leave entries (sign-in, business
 * set-up, roles, user access), values come masked, every filter works, only {@code audit.log.view} may read, the
 * table refuses update and delete, and another tenant's entries are invisible. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=audit-terms"
})
@AutoConfigureMockMvc
class AuditReportIntegrationTest {

    private static final String PASSWORD = "staff-pass-12345";
    private static final String URL = "/api/v1/audit-events";
    private static final String COMPANY = """
            {"registrationType":"REGULAR","gstin":"33ABCDE1234F1Z7","legalName":"Audit Medicals Private Limited",
             "pan":"ABCDE1234F","addressLine1":"1 Test Street","pin":"600001","city":"Chennai","stateCode":"33",
             "phone":"9876543210","email":"accounts@audit.test"}""";

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void writesAreRecordedMaskedFilterableAndReadOnlyForTheOwner() throws Exception {
        Instant start = Instant.now().minus(1, ChronoUnit.MINUTES);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "audit", "audit-terms");
        String ho = headOffice(owner);
        String roleCode = JsonPath.read(call(post("/api/v1/admin/roles"), owner.bearer(), """
                {"label":"Night shift","copyFrom":"PHARMACIST"}""").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.code");
        AppUser priya = staff(owner, "Priya Pharmacist", "PHARMACIST", ho);
        login(owner.email()).andExpect(status().isOk());
        String priyaBearer = "Bearer " + JsonPath.read(login(priya.getEmail()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
        String priyaUrl = "/api/v1/admin/users/" + priya.getId();
        call(post(priyaUrl + "/deactivate"), owner.bearer(), null).andExpect(status().isOk());

        // Filter lists: people of this tenant, kinds of record and actions with labels.
        call(get(URL + "/options"), owner.bearer(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.people.length()").value(2))
                .andExpect(jsonPath("$.people[?(@.id == '%s')].name".formatted(priya.getId()))
                        .value("Priya Pharmacist"))
                .andExpect(jsonPath("$.entityTypes[?(@.code == 'ROLE')].label").value("Role"))
                .andExpect(jsonPath("$.actions[?(@.code == 'SIGN_IN')].label").value("Signed in"));

        // Newest first: the deactivation is the last thing that happened.
        call(get(URL), owner.bearer(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("DEACTIVATE"))
                .andExpect(jsonPath("$.items[0].actionLabel").value("Deactivated"))
                .andExpect(jsonPath("$.items[0].entityType").value("USER"))
                .andExpect(jsonPath("$.items[0].entityId").value(priya.getId().toString()))
                .andExpect(jsonPath("$.items[0].userId").value(owner.userId().toString()))
                .andExpect(jsonPath("$.items[0].userName").value("Owner audit"))
                .andExpect(jsonPath("$.items[0].summary").value("Deactivated Priya Pharmacist"));

        // Company details: PAN, phone and email are masked; the legal name is kept.
        call(get(URL + "?entityType=COMPANY"), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].action").value("CREATE"))
                .andExpect(jsonPath("$.items[0].before").doesNotExist())
                .andExpect(jsonPath("$.items[0].after.legalName").value("Audit Medicals Private Limited"))
                .andExpect(jsonPath("$.items[0].after.pan").value("••••234F"))
                .andExpect(jsonPath("$.items[0].after.phone").value("••••3210"))
                .andExpect(jsonPath("$.items[0].after.email").value("a•••@audit.test"));

        // One record: the custom role.
        call(get(URL + "?entityType=ROLE&entityId=" + roleCode), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].summary").value("Created role Night shift"));

        // Areas of the product (PLT-12 "filter by module"): the options list them; an entry says which area it is in.
        call(get(URL + "/options"), owner.bearer(), null)
                .andExpect(jsonPath("$.modules[?(@.code == 'SETUP')].label").value("Business set-up"))
                .andExpect(jsonPath("$.modules[-1:].code").value("OTHER"));
        call(get(URL + "?module=SETUP"), owner.bearer(), null)
                .andExpect(jsonPath("$.items[?(@.entityType == 'COMPANY')].module").value("SETUP"))
                .andExpect(jsonPath("$.items[?(@.entityType == 'COMPANY')].moduleLabel").value("Business set-up"))
                .andExpect(jsonPath("$.items[?(@.module != 'SETUP')]").isEmpty());
        call(get(URL + "?module=PEOPLE"), owner.bearer(), null)
                .andExpect(jsonPath("$.items[?(@.entityType == 'COMPANY')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.entityType == 'ROLE')].module").value("PEOPLE"));
        call(get(URL + "?module=PEOPLE&entityType=COMPANY"), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?module=OTHER"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.module != 'OTHER')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.action == 'SIGN_IN')]").isEmpty()); // sign-ins are "People and access"
        call(get(URL + "?module=NOPE"), owner.bearer(), null).andExpect(status().isBadRequest());

        // By person and action: Priya signed in once.
        call(get(URL + "?userId=" + priya.getId() + "&action=SIGN_IN"), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].userName").value("Priya Pharmacist"));
        call(get(URL + "?action=SIGN_IN"), owner.bearer(), null).andExpect(jsonPath("$.totalItems").value(2));

        // Period: from inclusive, to exclusive; an empty or reversed period is refused.
        call(get(URL + "?from=" + start + "&to=" + Instant.now().plusSeconds(60)), owner.bearer(), null)
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.greaterThan(5)));
        call(get(URL + "?to=" + start), owner.bearer(), null).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?from=" + start + "&to=" + start), owner.bearer(), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUDIT_RANGE_INVALID"));
        call(get(URL + "?action=NOPE"), owner.bearer(), null).andExpect(status().isBadRequest());

        // Paging: size 2 gives pages; far past the end is just empty.
        call(get(URL + "?size=2"), owner.bearer(), null)
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalPages").value(org.hamcrest.Matchers.greaterThan(2)));
        call(get(URL + "?page=2147483647&size=200"), owner.bearer(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());

        // A pharmacist has no audit.log.view (Priya is deactivated now, but her access token still reads).
        call(get(URL), priyaBearer, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(get(URL + "/options"), priyaBearer, null).andExpect(status().isForbidden());

        // Insert-only, even for the database role the app uses.
        assertThatThrownBy(() -> TenantContext.runAsSystem(() -> jdbc.update(
                "update audit_log set summary = 'changed' where tenant_id = ?", owner.tenantId())))
                .hasMessageContaining("insert-only");
        assertThatThrownBy(() -> TenantContext.runAsSystem(() -> jdbc.update(
                "delete from audit_log where tenant_id = ?", owner.tenantId())))
                .hasMessageContaining("insert-only");
    }

    @Test
    void anotherTenantsEntriesAreInvisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "audita", "audit-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "auditb", "audit-terms");
        String roleA = JsonPath.read(call(post("/api/v1/admin/roles"), a.bearer(), """
                {"label":"Tenant A only"}""").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.code");
        login(a.email()).andExpect(status().isOk());

        call(get(URL), a.bearer(), null).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?userId=" + a.userId()), b.bearer(), null).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?entityType=ROLE&entityId=" + roleA), b.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b.bearer(), null)
                .andExpect(jsonPath("$.people.length()").value(1))
                .andExpect(jsonPath("$.people[0].id").value(b.userId().toString()));

        // Under B's tenant, RLS hides A's rows even without the tenant filter.
        Integer seen = TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.queryForObject("select count(*) from audit_log", Integer.class));
        assertThat(seen).isZero();
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String body) throws Exception {
        req.header("Authorization", bearer);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req);
    }

    private ResultActions login(String email) throws Exception {
        String password = email.endsWith("@staff.test") ? PASSWORD : "tenant-pass-123";
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    /** A staff account as an accepted invitation would leave it. */
    private AppUser staff(SignedUp owner, String name, String role, String branchId) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            AppUser user = new AppUser(owner.tenantId(), UUID.randomUUID() + "@staff.test",
                    passwordEncoder.encode(PASSWORD), name, Set.of(role), Instant.now());
            user.changeAccess(Set.of(role), Set.of(UUID.fromString(branchId)), owner.userId(), Instant.now());
            return users.save(user);
        });
    }

    private String headOffice(SignedUp owner) throws Exception {
        call(put("/api/v1/onboarding/business"), owner.bearer(), """
                {"businessType":"RETAIL","branchCount":"TWO_TO_FIVE","catalogueSize":"UNDER_2000",
                 "currentSoftware":"NONE","language":"EN"}""").andExpect(status().isOk());
        call(put("/api/v1/onboarding/company"), owner.bearer(), COMPANY).andExpect(status().isOk());
        String json = call(post("/api/v1/onboarding/branches"), owner.bearer(), """
                {"name":"Main shop","code":"HO","addressLine1":"1 Test Street","pin":"600001","city":"Chennai",
                 "stateCode":"33"}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }
}
