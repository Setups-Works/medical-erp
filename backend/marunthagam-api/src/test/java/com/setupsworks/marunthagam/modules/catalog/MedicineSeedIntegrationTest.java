package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The bundled medicine list (CAT-10) on PostgreSQL 17 with provider "seed": a synthetic CSV is loaded once at start-up
 * (bad rows skipped), searched with the typed text only, a pick fills the form fields, and saving a medicine from it
 * records source SEED. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=seed-terms",
        "meno.integrations.medicine.provider=seed",
        "meno.integrations.medicine.seed.file=src/test/resources/medicine-seed-sample.csv",
        "meno.integrations.medicine.seed.data-source=test-synthetic"
})
@AutoConfigureMockMvc
class MedicineSeedIntegrationTest {

    private static final String SEARCH = "/api/v1/medicine-reference/search";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void loadedOnceSearchedPickedAndSavedWithItsSource() throws Exception {
        // 5 rows in the file: the nameless one and the negative price are skipped, so 3 are loaded, with their source.
        assertThat(jdbc.queryForObject("select count(*) from ref_medicine_seed where data_source = 'test-synthetic'", Long.class))
                .isEqualTo(3);

        SignedUp a = CrossTenantSupport.signUp(mvc, "seeda", "seed-terms");
        String found = call(get(SEARCH + "?q=samplecillin"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.hits[0].name").value("Samplecillin 250 Capsule"))
                .andExpect(jsonPath("$.hits[0].manufacturer").value("Example Labs Ltd"))
                .andExpect(jsonPath("$.hits[0].mrp").value(52.0)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(found, "$.hits[1].productId");
        assertThat(id).matches("^SEED[A-F0-9]{12}$");

        // A composition also matches; nothing matching is an empty answer, not an error.
        call(get(SEARCH + "?q=demomycin"), a).andExpect(jsonPath("$.hits.length()").value(1));
        call(get(SEARCH + "?q=zzzzzz"), a).andExpect(status().isOk()).andExpect(jsonPath("$.hits.length()").value(0));
        call(get(SEARCH + "?q=a"), a).andExpect(status().isBadRequest());

        call(get("/api/v1/medicine-reference/products/" + id), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("seed")).andExpect(jsonPath("$.composition").value("Samplecillin (500mg)"))
                .andExpect(jsonPath("$.packType").value("Strip"));
        call(get("/api/v1/medicine-reference/products/SEED000000000000"), a).andExpect(status().isNotFound());

        // Saving a medicine filled from it remembers the list and the id as its source.
        String created = call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Samplecillin 500 Capsule\",\"referenceId\":\"" + id + "\"}"), a)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(created).contains("Samplecillin 500 Capsule");
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.queryForObject("select source || ':' || source_id from item", String.class))).isEqualTo("SEED:" + id);
    }

    @Test
    void signedOutIsRefused() throws Exception {
        mvc.perform(get(SEARCH + "?q=samplecillin")).andExpect(status().isUnauthorized());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
