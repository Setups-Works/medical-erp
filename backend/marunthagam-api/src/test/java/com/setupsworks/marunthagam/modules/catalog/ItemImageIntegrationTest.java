package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Medicine photos (CAT-13) on PostgreSQL 17: JPEG and PNG found from the bytes (a renamed text file is refused), the
 * size and count limits, order, the bytes served back, removal, audit entries, and cross-tenant isolation. Synthetic
 * images only (a few header bytes).
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=img-terms",
        "meno.catalog.images.max-per-item=3",
        "meno.catalog.images.max-bytes=2048"
})
@AutoConfigureMockMvc
class ItemImageIntegrationTest {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3, 4 };
    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 5, 6, 7, 8 };

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void photosAreCheckedOrderedServedAndRemoved() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "imga", "img-terms");
        UUID item = item(a, "Photo Tablet");

        call(get(url(item)), a).andExpect(status().isOk()).andExpect(jsonPath("$.images.length()").value(0))
                .andExpect(jsonPath("$.maxPerItem").value(3)).andExpect(jsonPath("$.maxBytes").value(2048));

        String first = upload(a, item, "front.png", PNG).andExpect(status().isCreated())
                .andExpect(jsonPath("$.position").value(1)).andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.name").value("front.png")).andReturn().getResponse().getContentAsString();
        String second = upload(a, item, "back.jpg", JPEG).andExpect(status().isCreated())
                .andExpect(jsonPath("$.position").value(2)).andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andReturn().getResponse().getContentAsString();
        UUID firstId = UUID.fromString(JsonPath.read(first, "$.id"));
        UUID secondId = UUID.fromString(JsonPath.read(second, "$.id"));

        // The type comes from the bytes: text named .png, an empty file and one over the size limit are refused.
        upload(a, item, "fake.png", "just some text".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILES_TYPE_NOT_ALLOWED"));
        upload(a, item, "empty.png", new byte[0]).andExpect(status().isBadRequest());
        byte[] big = new byte[3000];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        upload(a, item, "big.png", big).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILES_TOO_LARGE"));

        // The bytes come back as they went in, with their own type.
        byte[] back = call(get(url(item) + "/" + firstId + "/content"), a).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG)).andReturn().getResponse().getContentAsByteArray();
        assertThat(back).isEqualTo(PNG);

        // The limit: a third fits, a fourth does not; removing one makes room and keeps the order of the rest.
        upload(a, item, "side.png", PNG).andExpect(status().isCreated());
        upload(a, item, "extra.png", PNG).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CATALOG_IMAGE_LIMIT"));
        call(delete(url(item) + "/" + firstId), a).andExpect(status().isNoContent());
        call(get(url(item)), a).andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].id").value(secondId.toString()));
        upload(a, item, "again.png", PNG).andExpect(status().isCreated()).andExpect(jsonPath("$.position").value(4));
        call(delete(url(item) + "/" + firstId), a).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_IMAGE_NOT_FOUND"));

        // Audit on the medicine: four additions and one removal.
        assertThat(count(a, "select count(*) from audit_log where entity_type = 'ITEM' and summary like '%photo%'"))
                .isEqualTo(5);
    }

    @Test
    void anotherBusinessSeesNothingAndChangesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "imgb", "img-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "imgc", "img-terms");
        UUID item = item(a, "Private Photo Tablet");
        UUID image = UUID.fromString(JsonPath.read(upload(a, item, "mine.png", PNG).andReturn().getResponse()
                .getContentAsString(), "$.id"));

        call(get(url(item)), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CATALOG_ITEM_NOT_FOUND"));
        call(get(url(item) + "/" + image + "/content"), b).andExpect(status().isNotFound());
        call(delete(url(item) + "/" + image), b).andExpect(status().isNotFound());
        upload(b, item, "theirs.png", PNG).andExpect(status().isNotFound());
        call(get(url(item) + "/" + image + "/content"), a).andExpect(status().isOk());
        assertThat(count(a, "select count(*) from item_image")).isEqualTo(1);
    }

    @Test
    void signedOutIsRefused() throws Exception {
        UUID item = UUID.randomUUID();
        mvc.perform(get(url(item))).andExpect(status().isUnauthorized());
        mvc.perform(multipart(url(item)).file(new MockMultipartFile("file", "a.png", "image/png", PNG)))
                .andExpect(status().isUnauthorized());
    }

    /** The controller's path template, kept whole so the AgentGuardsTest can see this test calls it. */
    private static final String IMAGES = "/api/v1/items/{itemId}/images";

    private static String url(UUID item) {
        return IMAGES.replace("{itemId}", item.toString());
    }

    private UUID item(SignedUp who, String name) throws Exception {
        String res = call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.item.id"));
    }

    private ResultActions upload(SignedUp who, UUID item, String name, byte[] bytes) throws Exception {
        return mvc.perform(multipart(url(item)).file(new MockMultipartFile("file", name, "image/png", bytes))
                .header("Authorization", who.bearer()));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }
}
