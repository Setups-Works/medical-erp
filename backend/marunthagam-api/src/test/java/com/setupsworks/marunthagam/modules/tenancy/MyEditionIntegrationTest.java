package com.setupsworks.marunthagam.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The business type picked in set-up decides the edition (/api/v1/me/edition, PLT-02) and where people land (DSH-01). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class MyEditionIntegrationTest {

    private static final String URL = "/api/v1/me/edition";

    @Test
    void theEditionFollowsTheBusinessTypeAndBelongsToOneBusiness() throws Exception {
        SignedUp retailer = CrossTenantSupport.signUp(mvc, "edretail", "items-terms");
        SignedUp distributor = CrossTenantSupport.signUp(mvc, "edwhole", "items-terms");
        edition(retailer.bearer(), "BOTH");
        business(retailer, "RETAIL");
        edition(retailer.bearer(), "RETAIL");
        company(retailer);
        company(distributor);
        edition(retailer.bearer(), "RETAIL");
        edition(distributor.bearer(), "BOTH");
        // Chosen after the company step: the firm follows it.
        business(distributor, "WHOLESALE");
        edition(distributor.bearer(), "WHOLESALE");
        edition(retailer.bearer(), "RETAIL");
        business(retailer, "CHAIN");
        edition(retailer.bearer(), "RETAIL");
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        // The name given at sign-up, each business its own.
        mvc.perform(get(URL).header("Authorization", retailer.bearer())).andExpect(jsonPath("$.businessName").value("edretail Medicals"));
        mvc.perform(get(URL).header("Authorization", distributor.bearer())).andExpect(jsonPath("$.businessName").value("edwhole Medicals"));

        // A biller has no firm permission, still gets the edition, and lands on the billing page of the edition.
        lands(retailer, "/sales/pos");
        lands(distributor, "/wholesale/billing");
    }

    private void lands(SignedUp owner, String route) throws Exception {
        String biller = staffBearer(owner, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", biller)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/dashboard/home").header("Authorization", biller)).andExpect(status().isOk())
                .andExpect(jsonPath("$.landing").value(route));
    }

    private void edition(String bearer, String code) throws Exception {
        mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code)).andExpect(jsonPath("$.label").isNotEmpty());
    }

    private void business(SignedUp who, String type) throws Exception {
        String options = mvc.perform(get("/api/v1/onboarding/options").header("Authorization", who.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        save(who, "/api/v1/onboarding/business", """
                {"businessType":"%s","branchCount":"%s","catalogueSize":"%s","currentSoftware":"%s","language":"%s"}"""
                .formatted(type, first(options, "branch_count"), first(options, "catalogue_size"),
                        first(options, "current_software"), first(options, "language")));
    }

    private static String first(String options, String list) {
        return JsonPath.read(options, "$.lists." + list + "[0].code");
    }

    private void company(SignedUp who) throws Exception {
        save(who, "/api/v1/onboarding/company", """
                {"registrationType":"UNREGISTERED","legalName":"Sample Medicals","pan":"ABCDE1234F",
                 "addressLine1":"1 Test Street","pin":"600001","city":"Chennai","stateCode":"33"}""");
    }

    private void save(SignedUp who, String url, String json) throws Exception {
        mvc.perform(put(url).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
