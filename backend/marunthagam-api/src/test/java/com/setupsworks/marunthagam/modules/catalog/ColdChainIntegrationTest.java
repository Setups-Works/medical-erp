package com.setupsworks.marunthagam.modules.catalog;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Cold-chain medicines storage report (INV-14) on PostgreSQL 17: only medicines whose storage condition is cold chain
 * are listed, search / condition / inactive filters, paging, and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=cold-terms"
})
@AutoConfigureMockMvc
class ColdChainIntegrationTest {

    private static final String REPORT = "/api/v1/cold-chain-items";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void listsOnlyColdChainMedicinesAndKeepsThemToTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "colda", "cold-terms");
        UUID fridge = storage(a, "Fridge 2-8", true, "2", "8");
        UUID freezer = storage(a, "Freezer", true, "-20", "-10");
        UUID shelf = storage(a, "Below 25", false, null, "25");

        item(a, "Insulin Pen", fridge);
        item(a, "Vaccine Vial", fridge);
        item(a, "Frozen Plasma", freezer);
        item(a, "Cough Syrup", shelf);
        item(a, "No Condition", null);
        inactiveItem(a, "Old Insulin", fridge);

        // Only cold-chain ones, by storage condition then name; the condition's range comes with each row.
        call(get(REPORT), a).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Frozen Plasma"))
                .andExpect(jsonPath("$.items[0].storageName").value("Freezer"))
                .andExpect(jsonPath("$.items[0].minTempC").value(-20))
                .andExpect(jsonPath("$.items[1].storageName").value("Fridge 2-8"))
                .andExpect(jsonPath("$.items[1].maxTempC").value(8));
        call(get(REPORT + "?q=insulin"), a).andExpect(jsonPath("$.total").value(1));
        call(get(REPORT + "?storageConditionId=" + freezer), a).andExpect(jsonPath("$.total").value(1));
        call(get(REPORT + "?size=2&page=1"), a).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(REPORT + "?size=0"), a).andExpect(status().isBadRequest());
        call(get(REPORT + "?page=-1"), a).andExpect(status().isBadRequest());

        // Inactive medicines are left out unless asked for.
        call(get(REPORT + "?includeInactive=true"), a).andExpect(jsonPath("$.total").value(4));
    }

    @Test
    void anotherBusinessSeesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "coldc", "cold-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "coldd", "cold-terms");
        UUID fridge = storage(a, "Fridge", true, "2", "8");
        item(a, "Insulin", fridge);

        call(get(REPORT), a).andExpect(jsonPath("$.total").value(1));
        call(get(REPORT), b).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        call(get(REPORT + "?storageConditionId=" + fridge), b).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void signedOutIsRefused() throws Exception {
        mvc.perform(get(REPORT)).andExpect(status().isUnauthorized());
    }

    private UUID storage(SignedUp who, String name, boolean cold, String min, String max) throws Exception {
        String body = "{\"name\":\"%s\",\"coldChain\":%s%s%s}".formatted(name, cold,
                min == null ? "" : ",\"minTempC\":" + min, max == null ? "" : ",\"maxTempC\":" + max);
        String res = call(post("/api/v1/storage-conditions").contentType(MediaType.APPLICATION_JSON).content(body), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.id"));
    }

    private void inactiveItem(SignedUp who, String name, UUID storage) throws Exception {
        call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"storageConditionId\":\"%s\",\"active\":false}".formatted(name, storage)), who)
                .andExpect(status().isCreated());
    }

    private UUID item(SignedUp who, String name, UUID storage) throws Exception {
        String body = storage == null ? "{\"name\":\"%s\"}".formatted(name)
                : "{\"name\":\"%s\",\"storageConditionId\":\"%s\"}".formatted(name, storage);
        String res = call(post("/api/v1/items").contentType(MediaType.APPLICATION_JSON).content(body), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(res, "$.item.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
