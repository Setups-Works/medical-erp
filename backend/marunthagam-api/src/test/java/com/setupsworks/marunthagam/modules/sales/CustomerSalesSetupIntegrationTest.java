package com.setupsworks.marunthagam.modules.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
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

/** A wholesale customer's route and salesman (PTY-03) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerSalesSetupIntegrationTest {

    private static final String PATH = "/api/v1/customers/{customerId}/sales-setup";

    @Test
    void savedWithARouteAndHiddenFromAnotherBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "rt1", "items-terms");
        SignedUp stranger = CrossTenantSupport.signUp(mvc, "rt2", "items-terms");
        String id = retailer(owner);
        String url = PATH.replace("{customerId}", id);
        String route = JsonPath.read(mvc.perform(post("/api/v1/document-masters/routes")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"North beat\"}")
                .header("Authorization", owner.bearer())).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");

        save(url, owner, null, "{\"rateLevel\":\"B\",\"routeId\":\"%s\"}".formatted(route))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rateLevel").value("B"))
                .andExpect(jsonPath("$.routeId").value(route)).andExpect(jsonPath("$.version").value(0));
        save(url, owner, null, "{}").andExpect(status().isConflict());
        save(url, owner, "\"0\"", "{\"rateLevel\":\"Z\"}").andExpect(status().isBadRequest());
        save(url, owner, "\"0\"", "{\"routeId\":\"%s\"}".formatted(UUID.randomUUID()))
                .andExpect(status().isBadRequest());

        mvc.perform(get(url).header("Authorization", stranger.bearer())).andExpect(status().isNotFound());
        save(url, stranger, null, "{}").andExpect(status().isNotFound());
    }

    private ResultActions save(String url, SignedUp who, String version, String body) throws Exception {
        var request = put(url).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", who.bearer());
        return mvc.perform(version == null ? request : request.header("If-Match", version));
    }

    private String retailer(SignedUp who) throws Exception {
        String body = """
                {"name":"Alpha Retail Chemists","kind":"RETAILER","registrationType":"UNREGISTERED",
                 "contacts":[{"type":"PRIMARY","person":"Primary Person","mobile":"9876543210"}],
                 "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                               "city":"Example City"}],
                 "licences":[{"kind":"FSSAI","number":"12345678901234","validTo":"2030-03-31"}]}""";
        return JsonPath.read(mvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", who.bearer())).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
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
