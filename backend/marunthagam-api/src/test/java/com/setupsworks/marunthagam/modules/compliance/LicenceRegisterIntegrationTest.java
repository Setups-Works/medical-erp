package com.setupsworks.marunthagam.modules.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Drug licence management (CMP-05, PTY-04): own and parties' licences with their expiry status, filters, search, permissions, branch scoping and cross-tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class LicenceRegisterIntegrationTest {

    private static final String BASE = "/api/v1/licence-register";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void ownAndPartyLicencesShowTheirExpiryStatusAndFilters() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "licreg", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "licregb", "items-terms");
        UUID company = Uuids.v7();
        UUID main = Uuids.v7();
        UUID second = Uuids.v7();
        UUID retailer = Uuids.v7();
        UUID supplier = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, a.tenantId());
            for (Object[] br : new Object[][] { { main, "Main shop", "MAIN", true }, { second, "Second shop", "SEC", false } }) {
                jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())", br[0], a.tenantId(), company, br[1], br[2], br[3]);
            }
            own(a, company, null, "DRUG_WHOLESALE", "DL-W-1", "current_date + 200");
            own(a, company, main, "DRUG_RETAIL", "DL-R-MAIN", "current_date + 10");
            own(a, company, second, "DRUG_RETAIL", "DL-R-SEC", "current_date - 3");
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'RETAILER', 'Gamma Medicals', true, now(), now())", retailer, a.tenantId());
            jdbc.update("insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at) values (?, ?, 'SUPPLIER', 'Delta Pharma', true, now(), now())", supplier, a.tenantId());
            partyLicence(a, retailer, "DL-G-1", "current_date - 20");
            partyLicence(a, retailer, "DL-G-2", "current_date + 15");
            partyLicence(a, supplier, "DL-D-1", "current_date + 400");
            return null;
        });

        // Own: the owner sees every branch; statuses and counts are for everything shown.
        String own = call(get(BASE + "/own"), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3)).andExpect(jsonPath("$.expired").value(1)).andExpect(jsonPath("$.expiring").value(1)).andExpect(jsonPath("$.expiringDays").value(30))
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(JsonPath.<java.util.List<String>>read(own, "$.items[?(@.number == 'DL-R-SEC')].status")).containsExactly("EXPIRED");
        org.assertj.core.api.Assertions.assertThat(JsonPath.<java.util.List<String>>read(own, "$.items[?(@.number == 'DL-W-1')].status")).containsExactly("VALID");
        call(get(BASE + "/own?status=expiring"), a).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].number").value("DL-R-MAIN")).andExpect(jsonPath("$.items[0].daysLeft").value(10)).andExpect(jsonPath("$.items[0].kindLabel").value("Drug retail licence"));
        call(get(BASE + "/own?status=SOON"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LICENCE_STATUS_INVALID"));

        // Parties: soonest expiry first, status filters, search by party or number, paging.
        call(get(BASE + "/parties"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.items[0].number").value("DL-G-1")).andExpect(jsonPath("$.items[0].status").value("EXPIRED")).andExpect(jsonPath("$.items[1].status").value("EXPIRING"))
                .andExpect(jsonPath("$.items[2].status").value("VALID")).andExpect(jsonPath("$.items[0].partyName").value("Gamma Medicals"));
        call(get(BASE + "/parties?status=EXPIRED"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/parties?status=EXPIRING"), a).andExpect(jsonPath("$.items[0].number").value("DL-G-2"));
        call(get(BASE + "/parties?status=VALID"), a).andExpect(jsonPath("$.items[0].number").value("DL-D-1"));
        call(get(BASE + "/parties?q=delta"), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/parties?q=DL-G"), a).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "/parties?size=1&page=2"), a).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(3));

        // A branch manager at the main shop only sees that branch's own licence and the company's.
        String bm = staff(a, "BRANCH_MANAGER", main);
        mvc.perform(get(BASE + "/own").header("Authorization", bm)).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.expired").value(0));
        // Others don't hold the permission.
        String bo = staff(a, "BILLING_OPERATOR", main);
        mvc.perform(get(BASE + "/own").header("Authorization", bo)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/parties").header("Authorization", bo)).andExpect(status().isForbidden());

        // Another tenant sees none of it.
        call(get(BASE + "/own"), b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "/parties"), b).andExpect(jsonPath("$.totalItems").value(0));
    }

    private void own(SignedUp who, UUID company, UUID branch, String kind, String number, String validTo) {
        jdbc.update("insert into licence (id, tenant_id, company_id, branch_id, kind, number, valid_to, created_at, updated_at) values (?, ?, ?, ?, ?, ?, " + validTo + ", now(), now())", Uuids.v7(), who.tenantId(), company, branch, kind, number);
    }

    private void partyLicence(SignedUp who, UUID party, String number, String validTo) {
        jdbc.update("insert into party_licence (id, tenant_id, party_id, kind, form, number, valid_to, created_at, updated_at) values (?, ?, ?, 'DRUG', '20', ?, " + validTo + ", now(), now())", Uuids.v7(), who.tenantId(), party, number);
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private String staff(SignedUp owner, String role, UUID branch) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())", user.getId(), owner.tenantId(), branch));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
