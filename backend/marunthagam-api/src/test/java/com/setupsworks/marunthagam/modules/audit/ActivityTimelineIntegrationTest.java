package com.setupsworks.marunthagam.modules.audit;

import static org.assertj.core.api.Assertions.assertThat;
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
 * Activity timeline (/activity, DSH-07) on PostgreSQL 17: recent work shows as one-line summaries without values,
 * narrows by person, area and period, needs {@code audit.activity.view} (owner, branch manager), and another tenant's
 * activity is invisible. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=activity-terms"
})
@AutoConfigureMockMvc
class ActivityTimelineIntegrationTest {

    private static final String PASSWORD = "staff-pass-12345";
    private static final String URL = "/api/v1/activity";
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
    void recentActivityShowsSummariesOnlyAndNarrowsByPersonAreaAndPeriod() throws Exception {
        Instant start = Instant.now().minus(1, ChronoUnit.MINUTES);
        SignedUp owner = CrossTenantSupport.signUp(mvc, "activity", "activity-terms");
        String ho = headOffice(owner);
        call(post("/api/v1/admin/roles"), owner.bearer(), """
                {"label":"Night shift","copyFrom":"PHARMACIST"}""").andExpect(status().isCreated());

        String all = call(get(URL), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].userName").isNotEmpty())
                .andExpect(jsonPath("$.items[0].before").doesNotExist())
                .andExpect(jsonPath("$.items[0].after").doesNotExist())
                .andExpect(jsonPath("$.items[0].ip").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        int total = JsonPath.read(all, "$.totalItems");
        assertThat(total).isGreaterThan(1);

        // Newest first.
        call(get(URL + "?size=1"), owner.bearer(), null).andExpect(jsonPath("$.items[0].entityType").value("ROLE"))
                .andExpect(jsonPath("$.items[0].module").value("PEOPLE"))
                .andExpect(jsonPath("$.items[0].moduleLabel").value("People and access"))
                .andExpect(jsonPath("$.totalPages").value(total));

        call(get(URL + "?module=PEOPLE"), owner.bearer(), null).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?module=SETUP"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].module").value("SETUP"));
        call(get(URL + "?module=INVENTORY"), owner.bearer(), null).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?module=OTHER"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(total)));
        call(get(URL + "?module=NOPE"), owner.bearer(), null).andExpect(status().isBadRequest());

        call(get(URL + "?userId=" + owner.userId()), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(total));
        call(get(URL + "?userId=" + UUID.randomUUID()), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(0));

        call(get(URL + "?from=" + start + "&to=" + Instant.now().plus(1, ChronoUnit.HOURS)), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(total));
        call(get(URL + "?from=" + Instant.now().plus(1, ChronoUnit.HOURS)), owner.bearer(), null)
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?from=" + Instant.now() + "&to=" + start), owner.bearer(), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUDIT_RANGE_INVALID"));
        call(get(URL + "?page=0&size=0"), owner.bearer(), null).andExpect(status().isBadRequest());
        call(get(URL + "?page=999"), owner.bearer(), null).andExpect(jsonPath("$.items.length()").value(0));

        call(get(URL + "/options"), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.people[0].id").value(owner.userId().toString()))
                .andExpect(jsonPath("$.modules[0].code").value("PEOPLE"));
        assertThat(ho).isNotBlank();
    }

    @Test
    void anEntryCarriesTheBranchOfItsRecord() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "activitybr", "activity-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "activitybx", "activity-terms");
        UUID ho = UUID.fromString(headOffice(owner));
        UUID theirs = UUID.fromString(headOffice(other));
        com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            // Every kind of record can be looked up, whatever table it lives in.
            for (var kind : com.setupsworks.marunthagam.modules.audit.api.AuditEntity.values()) {
                assertThat(branchStore.branchOf(owner.tenantId(), kind.name(), UUID.randomUUID().toString(), null)).isNull();
            }
            // Another business's branch is never recorded.
            assertThat(branchStore.branchOf(owner.tenantId(), "ITEM", null, theirs)).isNull();
            recorder.record(com.setupsworks.marunthagam.modules.audit.api.AuditEvent.of(
                    com.setupsworks.marunthagam.modules.audit.api.AuditAction.UPDATE,
                    com.setupsworks.marunthagam.modules.audit.api.AuditEntity.ITEM, UUID.randomUUID(), "Set the stock limits")
                    .after(java.util.Map.of("branchId", ho.toString())));
            return null;
        });
        int before = JsonPath.read(call(get(URL), owner.bearer(), null).andReturn().getResponse().getContentAsString(), "$.totalItems");
        call(get(URL + "?branchId=" + ho), owner.bearer(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].summary").value("Set the stock limits"))
                .andExpect(jsonPath("$.items[0].branchName").isNotEmpty())
                .andExpect(jsonPath("$.totalItems").value(org.hamcrest.Matchers.lessThan(before)));
        call(get(URL + "?branchId=" + ho), other.bearer(), null).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), owner.bearer(), null).andExpect(jsonPath("$.branches[0].id").value(ho.toString()));
    }

    @Autowired
    com.setupsworks.marunthagam.modules.audit.repository.AuditBranchStore branchStore;

    @Autowired
    com.setupsworks.marunthagam.modules.audit.api.AuditRecorder recorder;

    @Test
    void branchManagerMayReadButAPharmacistMayNot() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "activityp", "activity-terms");
        String ho = headOffice(owner);
        AppUser manager = staff(owner, "Mani Manager", "BRANCH_MANAGER", ho);
        AppUser priya = staff(owner, "Priya Pharmacist", "PHARMACIST", ho);
        String managerBearer = bearerOf(manager);
        String priyaBearer = bearerOf(priya);

        call(get(URL), managerBearer, null).andExpect(status().isOk());
        call(get(URL + "/options"), managerBearer, null).andExpect(status().isOk());
        call(get(URL), priyaBearer, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        call(get(URL + "/options"), priyaBearer, null).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherTenantsActivityIsInvisible() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "activitya", "activity-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "activityb", "activity-terms");
        call(post("/api/v1/admin/roles"), a.bearer(), """
                {"label":"Tenant A only"}""").andExpect(status().isCreated());

        call(get(URL + "?module=PEOPLE"), a.bearer(), null).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL), b.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?userId=" + a.userId()), b.bearer(), null).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b.bearer(), null)
                .andExpect(jsonPath("$.people.length()").value(1))
                .andExpect(jsonPath("$.people[0].id").value(b.userId().toString()));
    }

    private String bearerOf(AppUser user) throws Exception {
        return "Bearer " + JsonPath.read(login(user.getEmail()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.accessToken");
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
