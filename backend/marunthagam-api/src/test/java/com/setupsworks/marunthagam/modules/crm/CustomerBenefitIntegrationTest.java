package com.setupsworks.marunthagam.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** PTY-08 / CRM-08: an unknown (or another business's) customer has no benefits (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms"
})
@AutoConfigureMockMvc
class CustomerBenefitIntegrationTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void nothingForACustomerOfAnotherBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "crmbenefit", "crm-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "crmbenefit2", "crm-terms");
        String theirs = JsonPath.read(mvc.perform(post("/api/v1/customers").header("Authorization", other.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Synthetic Customer","kind":"RETAIL","registrationType":"UNREGISTERED",
                         "contacts":[{"type":"PRIMARY","person":"Synthetic Customer","mobile":"9876500055"}],
                         "addresses":[{"type":"BILLING","line1":"1 Example Street","pincode":"400001","stateCode":"27",
                                       "city":"Example City"}], "licences":[]}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/v1/crm/customers/{id}/benefits", theirs)
                        .header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.points").value(0));
    }
}
