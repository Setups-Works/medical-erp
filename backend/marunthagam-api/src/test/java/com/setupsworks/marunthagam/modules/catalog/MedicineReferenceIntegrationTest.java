package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Failure;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Hit;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.MedicineLookupException;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Notes;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Product;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.SearchResult;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Medicine reference for Add medicine (CAT-24 / INT-12): the search and product endpoints, their error codes, the
 * per-tenant limit, tenant isolation, and the source recorded on a medicine saved from a reference. The provider is
 * a stub: no live calls in CI. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=ref-terms",
        "meno.catalog.medicine-reference.lookups-per-minute-per-tenant=5"
})
@AutoConfigureMockMvc
class MedicineReferenceIntegrationTest {

    private static final String REF = "/api/v1/medicine-reference";
    private static final String ID = "DDID9KTH4EA3";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    MedicineReference reference;

    @BeforeEach
    void stub() {
        when(reference.source()).thenReturn("drugdb");
        when(reference.search(anyString(), anyInt())).thenReturn(new SearchResult("Dolx 650", 1,
                List.of(new Hit(ID, "Dolo 650 Tablet", "Paracetamol (650mg)", "Tablet", "Micro Labs Ltd",
                        "strip of 15 tablets", new BigDecimal("32.28"))),
                new Notes(true, "dolo 650", false, List.of())));
        when(reference.product(ID)).thenReturn(new Product(ID, "Dolo 650 Tablet", "Paracetamol (650mg)", "Tablet",
                "Micro Labs Ltd", "Strip", new BigDecimal("15"), "strip of 15 tablets", new BigDecimal("32.28"),
                "active", List.of("Pain relief", "Treatment of Fever"), "PAIN ANALGESICS", "drugdb",
                Instant.parse("2026-12-06T10:00:00Z")));
    }

    @Test
    void searchReturnsMatchesAndNotesAndIsNeverCached() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "refsearch", "ref-terms");

        call(get(REF + "/search?q=Dolx 650&limit=5"), owner).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.source").value("drugdb"))
                .andExpect(jsonPath("$.hits[0].productId").value(ID))
                .andExpect(jsonPath("$.hits[0].name").value("Dolo 650 Tablet"))
                .andExpect(jsonPath("$.hits[0].mrp").value(32.28))
                .andExpect(jsonPath("$.notes.fuzzy").value(true)).andExpect(jsonPath("$.notes.searchedAs").value("dolo 650"));
        verify(reference).search("Dolx 650", 5);
    }

    @Test
    void badInputNeverReachesTheProvider() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "refbad", "ref-terms");

        call(get(REF + "/search?q=d"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_REFERENCE_QUERY_INVALID"));
        call(get(REF + "/search?q=" + "x".repeat(81)), owner).andExpect(status().isBadRequest());
        call(get(REF + "/products/not-an-id"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_REFERENCE_ID_INVALID"));
        verify(reference, never()).search(anyString(), anyInt());
        verify(reference, never()).product(anyString());
    }

    @Test
    void productReturnsOnlyTheFormFields() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "refproduct", "ref-terms");

        call(get(REF + "/products/" + ID), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.packType").value("Strip")).andExpect(jsonPath("$.packQuantity").value(15))
                .andExpect(jsonPath("$.composition").value("Paracetamol (650mg)"))
                .andExpect(jsonPath("$.primaryUse[0]").value("Pain relief"))
                .andExpect(jsonPath("$.therapeuticClass").value("PAIN ANALGESICS"))
                .andExpect(jsonPath("$.source").value("drugdb"));
    }

    @Test
    void providerFailuresMapToTheDocumentedCodes() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "referr", "ref-terms");
        when(reference.product("DDIDGONE0000")).thenThrow(new MedicineLookupException(Failure.NOT_FOUND, "x"));
        when(reference.product("DDIDDOWN0000")).thenThrow(new MedicineLookupException(Failure.UNAVAILABLE, "x"));
        when(reference.product("DDIDBUSY0000")).thenThrow(new MedicineLookupException(Failure.RATE_LIMITED, "x", 30));

        call(get(REF + "/products/DDIDGONE0000"), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATALOG_REFERENCE_NOT_FOUND"));
        call(get(REF + "/products/DDIDDOWN0000"), owner).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CATALOG_REFERENCE_UNAVAILABLE"));
        call(get(REF + "/products/DDIDBUSY0000"), owner).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CATALOG_REFERENCE_RATE_LIMITED"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(30));
    }

    @Test
    void theLimitIsPerTenantAndOneTenantNeverUsesUpAnothers() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "refa", "ref-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "refb", "ref-terms");

        for (int i = 0; i < 5; i++) {
            call(get(REF + "/search?q=dolo"), a).andExpect(status().isOk());
        }
        call(get(REF + "/search?q=dolo"), a).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CATALOG_REFERENCE_RATE_LIMITED"));
        call(get(REF + "/search?q=dolo"), b).andExpect(status().isOk());
    }

    @Test
    void needsASignedInUser() throws Exception {
        mvc.perform(get(REF + "/search?q=dolo")).andExpect(status().isUnauthorized());
        mvc.perform(get(REF + "/products/" + ID)).andExpect(status().isUnauthorized());
    }

    @Test
    void aMedicineSavedFromAReferenceKeepsItsSourceInItsOwnTenantOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "refsaveA", "ref-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "refsaveB", "ref-terms");

        call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Dolo 650 Tablet","composition":"Paracetamol (650mg)","manufacturerName":"Micro Labs Ltd",
                 "dosageForm":"Tablet","packType":"Strip","packQuantity":"15","referenceId":"%s"}""".formatted(ID)), a)
                .andExpect(status().isCreated());

        assertThat(rows(a, "select source || ':' || source_id from item where name = 'Dolo 650 Tablet'"))
                .containsExactly("DRUGDB:" + ID);
        assertThat(rows(a, "select after::text from audit_log where entity_type = 'ITEM' and action = 'CREATE'").get(0))
                .contains("\"source\": \"DRUGDB\"").contains(ID);
        assertThat(rows(b, "select name from item where name = 'Dolo 650 Tablet'")).isEmpty();

        // A made-up id is refused by the API, never stored.
        call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Other\",\"referenceId\":\"abc\"}"), a).andExpect(status().isBadRequest());
        // Without a reference the source stays MANUAL.
        call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"By hand\"}"), a)
                .andExpect(status().isCreated());
        assertThat(rows(a, "select source from item where name = 'By hand'")).containsExactly("MANUAL");
    }

    @Test
    void savingAddsTheMissingMastersOnceAndOnlyInItsOwnTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "refmastA", "ref-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "refmastB", "ref-terms");
        String body = """
                {"name":"%s","brand":"Accel Plus","composition":"Aceclofenac (100mg) + Paracetamol (325mg)",
                 "manufacturerName":"Demo Labs Ltd","marketedBy":"Demo Marketing","categoryName":"Pain relief",
                 "therapeuticClassName":"Pain relief","packUnitName":"Refill pouch","referenceId":"%s"}""";
        // The second medicine names the same masters: they are reused, not added again.
        for (String name : List.of("Accel Plus Tablet", "Accel Plus Forte Tablet")) {
            call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON).content(body.formatted(name, ID)), a)
                    .andExpect(status().isCreated());
        }

        assertThat(rows(a, "select b.name || ':' || m.name || ':' || k.name from brand b join manufacturer m "
                + "on m.id = b.manufacturer_id join manufacturer k on k.id = b.marketer_id where b.name = 'Accel Plus'"))
                .containsExactly("Accel Plus:Demo Labs Ltd:Demo Marketing");
        assertThat(rows(a, "select kind from item_category where name = 'Pain relief' order by kind"))
                .containsExactly("CATEGORY", "THERAPEUTIC_CLASS");
        assertThat(rows(a, "select code from unit where name = 'Refill pouch'")).containsExactly("REFILLPOUC");
        assertThat(rows(a, "select name from salt where name in ('Aceclofenac', 'Paracetamol') order by name"))
                .containsExactly("Aceclofenac", "Paracetamol");
        assertThat(rows(a, "select id::text from composition")).hasSize(1);
        assertThat(rows(a, "select id::text from item where category_id is not null and therapeutic_class_id is not null "
                + "and pack_unit_id is not null")).hasSize(2);
        assertThat(rows(a, "select summary from audit_log where action = 'CREATE' and entity_type = 'BRAND'"))
                .containsExactly("Added brand Accel Plus");
        assertThat(rows(b, "select name from brand where name = 'Accel Plus'")).isEmpty();
        assertThat(rows(b, "select name from item_category where name = 'Pain relief'")).isEmpty();

        // A refused medicine (same name and pack) leaves no new master behind.
        call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON).content(
                "{\"name\":\"Accel Plus Tablet\",\"brand\":\"Orphan\",\"categoryName\":\"Orphan\"}"), a)
                .andExpect(status().isConflict());
        assertThat(rows(a, "select name from item_category where name = 'Orphan'")).isEmpty();

        // An inactive group is named, not silently used or added twice.
        TenantContext.callAs(a.tenantId(), a.userId(),
                () -> jdbc.update("update item_category set is_active = false where kind = 'CATEGORY' and name = 'Pain relief'"));
        call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Third\",\"categoryName\":\"pain RELIEF\"}"), a).andExpect(status().isBadRequest());
    }

    private List<String> rows(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForList(sql, String.class));
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
            SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
