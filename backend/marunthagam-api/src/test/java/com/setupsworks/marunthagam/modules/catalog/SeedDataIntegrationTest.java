package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.File;
import java.util.List;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import net.minidev.json.JSONValue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Staging seed data (card #373): posts every record of {@code scripts/dev/seed-staging.data.json} through the real
 * API, so the file the seed script sends can never drift out of what the validation layers accept. Synthetic data only.
 * The file's items, suppliers and customers must also stay invisible to a second business (cross-tenant).
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=seed-terms"
})
@AutoConfigureMockMvc
class SeedDataIntegrationTest {

    private static final File DATA = new File("../../scripts/dev/seed-staging.data.json");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void everySeedRecordIsAcceptedAndStaysInsideItsTenant() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "seed", "seed-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "seedother", "seed-terms");

        int items = load(owner, "$.items", "/api/v1/items");
        int suppliers = load(owner, "$.suppliers", "/api/v1/suppliers");
        int customers = load(owner, "$.customers", "/api/v1/customers");
        assertThat(items).isEqualTo(24);
        assertThat(suppliers).isEqualTo(6);
        assertThat(customers).isEqualTo(6);

        String mine = mvc.perform(get("/api/v1/items").header("Authorization", owner.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(mine, "$.items.length()")).isPositive();
        String theirs = mvc.perform(get("/api/v1/items").header("Authorization", other.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(theirs, "$.items.length()")).isZero();
    }

    private int load(SignedUp who, String path, String url) throws Exception {
        List<Object> records = JsonPath.parse(DATA).read(path);
        for (Object record : records) {
            mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(JSONValue.toJSONString(record))
                    .header("Authorization", who.bearer())).andExpect(status().isCreated());
        }
        return records.size();
    }
}
